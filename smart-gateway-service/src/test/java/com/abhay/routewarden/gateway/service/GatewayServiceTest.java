package com.abhay.routewarden.gateway.service;

import com.sun.net.httpserver.HttpServer;
import com.abhay.routewarden.gateway.dto.AccessEvent;
import com.abhay.routewarden.gateway.dto.GatewayApiKey;
import com.abhay.routewarden.gateway.dto.GatewayRoute;
import com.abhay.routewarden.gateway.dto.HeaderRule;
import com.abhay.routewarden.gateway.dto.IdempotencyRecord;
import com.abhay.routewarden.gateway.event.AccessEventPublisher;
import com.abhay.routewarden.gateway.model.RateLimitResult;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Runs GatewayService against a real HTTP backend on a random local port.
 * Redis-backed services and the Kafka publisher are mocked.
 */
class GatewayServiceTest {

    private static final String PLAIN_KEY = "gk_test-key-for-organization-one";

    private static HttpServer backend;
    private static String backendUrl;
    private static final AtomicInteger backendCalls = new AtomicInteger();
    private static final Map<String, String> lastRequest = new ConcurrentHashMap<>();

    private final RouteRegistry routeRegistry = new RouteRegistry();
    private final ApiKeyRegistry apiKeyRegistry = new ApiKeyRegistry();
    private final RateLimitService rateLimitService = mock(RateLimitService.class);
    private final IdempotencyService idempotencyService = mock(IdempotencyService.class);
    private final AccessEventPublisher accessEventPublisher = mock(AccessEventPublisher.class);
    private GatewayService gatewayService;

    @BeforeAll
    static void startBackend() throws IOException {
        backend = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        backend.createContext("/", exchange -> {
            backendCalls.incrementAndGet();
            String path = exchange.getRequestURI().getRawPath();
            lastRequest.clear();
            lastRequest.put("method", exchange.getRequestMethod());
            lastRequest.put("path", path);
            lastRequest.put("query", String.valueOf(exchange.getRequestURI().getRawQuery()));
            exchange.getRequestHeaders().forEach((name, values) -> lastRequest.put("h:" + name.toLowerCase(), String.join(",", values)));
            lastRequest.put("body", new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            if(path.endsWith("/slow")) {
                try {
                    Thread.sleep(1500);
                }
                catch(InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
            }
            byte[] response = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("Server", "backend/1.0");
            exchange.sendResponseHeaders(201, response.length);
            try(OutputStream out = exchange.getResponseBody()) {
                out.write(response);
            }
        });
        backend.start();
        backendUrl = "http://127.0.0.1:" + backend.getAddress().getPort();
    }

    @AfterAll
    static void stopBackend() {
        backend.stop(0);
    }

    @BeforeEach
    void setUp() {
        backendCalls.set(0);
        when(rateLimitService.check(any(), anyString())).thenReturn(RateLimitResult.skipped());
        gatewayService = new GatewayService(routeRegistry, JsonMapper.builder().build(), rateLimitService,
                idempotencyService, apiKeyRegistry, accessEventPublisher,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build());

        GatewayRoute orders = route("orders", "/shop/orders/**", "/v1/orders", 2000);
        orders.setHeaderRules(List.of(
                rule("REQUEST", "ADD", "X-Tenant", "shop"),
                rule("RESPONSE", "REMOVE", "Server", null)));
        GatewayRoute slow = route("slow", "/shop/slow", "/slow", 300);
        GatewayRoute payments = route("payments", "/shop/payments/**", "/payments", 2000);
        payments.setIdempotencyEnabled(true);
        payments.setAllowedMethods(Set.of("POST"));

        routeRegistry.replaceAll(List.of(orders, slow, payments));
        apiKeyRegistry.replaceAll(List.of(
                new GatewayApiKey(10L, 1L, "gk_test-key", ApiKeyRegistry.sha256Hex(PLAIN_KEY)),
                new GatewayApiKey(20L, 2L, "gk_other", ApiKeyRegistry.sha256Hex("gk_key-of-another-organization"))));
    }

    @Test
    void forwardsToTargetWithPrefixQueryAndHeaderRules() {
        MockHttpServletRequest request = request("GET", "/shop/orders/7/items");
        request.setQueryString("expand=true");
        request.addHeader("X-Tenant", "attacker");

        ResponseEntity<byte[]> response = gatewayService.handle(request);

        assertThat(response.getStatusCode().value()).isEqualTo(201);
        assertThat(new String(response.getBody(), StandardCharsets.UTF_8)).isEqualTo("{\"ok\":true}");
        assertThat(lastRequest.get("path")).isEqualTo("/v1/orders/7/items");
        assertThat(lastRequest.get("query")).isEqualTo("expand=true");
        assertThat(lastRequest.get("h:x-tenant")).isEqualTo("shop");
        assertThat(lastRequest).doesNotContainKey("h:x-api-key");
        assertThat(lastRequest.get("h:x-routewarden-route-id")).isEqualTo("orders");
        assertThat(response.getHeaders().getFirst("Server")).isNull();
        assertThat(response.getHeaders().getFirst("X-Correlation-ID")).isNotBlank();

        ArgumentCaptor<AccessEvent> event = ArgumentCaptor.forClass(AccessEvent.class);
        verify(accessEventPublisher).publish(event.capture());
        assertThat(event.getValue().outcome()).isEqualTo("FORWARDED");
        assertThat(event.getValue().statusCode()).isEqualTo(201);
        assertThat(event.getValue().apiKeyId()).isEqualTo(10L);
    }

    @Test
    void rejectsMissingWrongAndForeignApiKeys() {
        MockHttpServletRequest missing = new MockHttpServletRequest("GET", "/shop/orders/1");
        MockHttpServletRequest wrong = new MockHttpServletRequest("GET", "/shop/orders/1");
        wrong.addHeader("X-API-Key", "gk_does-not-exist");
        MockHttpServletRequest foreign = new MockHttpServletRequest("GET", "/shop/orders/1");
        foreign.addHeader("X-API-Key", "gk_key-of-another-organization");

        assertThat(gatewayService.handle(missing).getStatusCode().value()).isEqualTo(401);
        assertThat(gatewayService.handle(wrong).getStatusCode().value()).isEqualTo(401);
        assertThat(gatewayService.handle(foreign).getStatusCode().value()).isEqualTo(401);
        assertThat(backendCalls.get()).isZero();
    }

    @Test
    void unknownPathIs404AndWrongMethodIs405() {
        assertThat(gatewayService.handle(request("GET", "/nothing")).getStatusCode().value()).isEqualTo(404);

        ResponseEntity<byte[]> response = gatewayService.handle(request("DELETE", "/shop/orders/1"));
        assertThat(response.getStatusCode().value()).isEqualTo(405);
        assertThat(response.getHeaders().getFirst("Allow")).contains("GET");
        assertThat(backendCalls.get()).isZero();
    }

    @Test
    void rateLimitedRequestsNeverReachTheBackend() {
        when(rateLimitService.check(any(), anyString())).thenReturn(new RateLimitResult(false, 5, 0, 42));

        ResponseEntity<byte[]> response = gatewayService.handle(request("GET", "/shop/orders/1"));

        assertThat(response.getStatusCode().value()).isEqualTo(429);
        assertThat(response.getHeaders().getFirst("Retry-After")).isEqualTo("42");
        assertThat(backendCalls.get()).isZero();
    }

    @Test
    void slowBackendTimesOutWith504() {
        ResponseEntity<byte[]> response = gatewayService.handle(request("GET", "/shop/slow"));

        assertThat(response.getStatusCode().value()).isEqualTo(504);
    }

    @Test
    void retriedPostIsAnsweredFromTheStoredResponse() {
        IdempotencyRecord stored = new IdempotencyRecord(IdempotencyRecord.COMPLETED, "fingerprint", 201,
                Map.of("Content-Type", List.of("application/json")), "{\"orderId\":99}".getBytes(StandardCharsets.UTF_8));
        when(idempotencyService.reserve(any(), anyString(), anyString())).thenReturn(
                new IdempotencyService.Reservation(IdempotencyService.Outcome.REPLAY, "key", stored));

        MockHttpServletRequest request = request("POST", "/shop/payments/charge");
        request.addHeader("Idempotency-Key", "abc-123");
        request.setContent("{\"amount\":10}".getBytes(StandardCharsets.UTF_8));

        ResponseEntity<byte[]> response = gatewayService.handle(request);

        assertThat(response.getStatusCode().value()).isEqualTo(201);
        assertThat(response.getHeaders().getFirst("Idempotent-Replayed")).isEqualTo("true");
        assertThat(new String(response.getBody(), StandardCharsets.UTF_8)).isEqualTo("{\"orderId\":99}");
        assertThat(backendCalls.get()).isZero();
    }

    @Test
    void firstPostIsForwardedAndItsResponseStored() {
        when(idempotencyService.reserve(any(), anyString(), anyString())).thenReturn(
                new IdempotencyService.Reservation(IdempotencyService.Outcome.ACQUIRED, "key", null));

        MockHttpServletRequest request = request("POST", "/shop/payments/charge");
        request.addHeader("Idempotency-Key", "abc-123");
        request.setContent("{\"amount\":10}".getBytes(StandardCharsets.UTF_8));

        ResponseEntity<byte[]> response = gatewayService.handle(request);

        assertThat(response.getStatusCode().value()).isEqualTo(201);
        assertThat(lastRequest.get("body")).isEqualTo("{\"amount\":10}");
        verify(idempotencyService).complete(any(), anyString(), org.mockito.ArgumentMatchers.eq(201), any(), any());
    }

    private static MockHttpServletRequest request(String method, String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        request.addHeader("X-API-Key", PLAIN_KEY);
        return request;
    }

    private static GatewayRoute route(String routeId, String pattern, String prefix, int timeoutMs) {
        GatewayRoute route = new GatewayRoute();
        route.setOrganizationId(1L);
        route.setRouteId(routeId);
        route.setPathPattern(pattern);
        route.setTargetBaseUrl(backendUrl);
        route.setTargetPathPrefix(prefix);
        route.setResponseTimeoutMs(timeoutMs);
        route.setApiKeyRequired(true);
        route.setActive(true);
        route.setAllowedMethods(Set.of("GET", "POST"));
        return route;
    }

    private static HeaderRule rule(String direction, String action, String name, String value) {
        HeaderRule rule = new HeaderRule();
        rule.setDirection(direction);
        rule.setAction(action);
        rule.setHeaderName(name);
        rule.setHeaderValue(value);
        return rule;
    }
}
