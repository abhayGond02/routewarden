package com.abhay.routewarden.gateway.service;

import com.abhay.routewarden.gateway.dto.AccessEvent;
import com.abhay.routewarden.gateway.dto.GatewayApiKey;
import com.abhay.routewarden.gateway.dto.IdempotencyRecord;
import com.abhay.routewarden.gateway.event.AccessEventPublisher;
import com.abhay.routewarden.gateway.exception.GatewayPolicyException;
import com.abhay.routewarden.gateway.model.CompiledRoute;
import com.abhay.routewarden.gateway.dto.GatewayErrorResponse;
import com.abhay.routewarden.gateway.dto.GatewayRoute;
import com.abhay.routewarden.gateway.model.RateLimitResult;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The heart of the gateway. Every request that is not /health ends up in {@link #handle}:
 *
 *   1. find the route whose pathPattern matches the URL       -> 404 ROUTE_NOT_FOUND
 *   2. check the HTTP method is allowed                        -> 405 METHOD_NOT_ALLOWED
 *   3. check the X-API-Key header (if the route requires it)   -> 401 UNAUTHORIZED
 *   4. check the rate limit in Redis                           -> 429 RATE_LIMITED
 *   5. idempotency: replay a stored response for a retried POST
 *   6. forward the request to the target service and return its response
 *   7. (always) publish an access event to Kafka for analytics-service
 *
 * Steps 1, 2 and 4 come from the course (SpringBootProject 06); 3, 5, 6 and 7 complete it.
 */
@Service
public class GatewayService {

    private static final Logger log = LoggerFactory.getLogger(GatewayService.class);

    public static final String API_KEY_HEADER = "X-API-Key";
    public static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    private static final int MAX_BODY_BYTES = 10 * 1024 * 1024;
    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 200;

    private final RouteRegistry routeRegistry;
    private final ObjectMapper objectMapper;
    private final RateLimitService rateLimitService;
    private final IdempotencyService idempotencyService;
    private final ApiKeyRegistry apiKeyRegistry;
    private final AccessEventPublisher accessEventPublisher;
    private final HttpClient httpClient;

    public GatewayService(RouteRegistry routeRegistry, ObjectMapper objectMapper,
                          RateLimitService rateLimitService, IdempotencyService idempotencyService,
                          ApiKeyRegistry apiKeyRegistry, AccessEventPublisher accessEventPublisher,
                          HttpClient httpClient) {
        this.routeRegistry = routeRegistry;
        this.objectMapper = objectMapper;
        this.rateLimitService = rateLimitService;
        this.idempotencyService = idempotencyService;
        this.apiKeyRegistry = apiKeyRegistry;
        this.accessEventPublisher = accessEventPublisher;
        this.httpClient = httpClient;
    }

    public ResponseEntity<byte[]> handle(HttpServletRequest request) {
        long startedAt = System.nanoTime();

        String outcome = "TARGET_ERROR";
        int statusCode = HttpStatus.INTERNAL_SERVER_ERROR.value();
        boolean rateLimited = false;
        HttpHeaders policyHeaders = new HttpHeaders();

        String correlationId = correlationId(request);

        // [completed] declared here so the finally block can report them to analytics
        GatewayRoute route = null;
        GatewayApiKey apiKey = null;
        Long targetDurationMs = null;
        IdempotencyService.Reservation reservation = null;

        try {
            Optional<CompiledRoute> matchedRoute = routeRegistry.find(request.getRequestURI());

            if(!matchedRoute.isPresent()) {
                outcome = "ROUTE_NOT_FOUND";
                statusCode = HttpStatus.NOT_FOUND.value();

                return error(HttpStatus.NOT_FOUND, "No active route matches this request",
                        correlationId, null);
            }

            CompiledRoute compiledRoute = matchedRoute.get();
            route = compiledRoute.getGatewayRoute();

            if(!route.getAllowedMethods().contains(request.getMethod())) {
                outcome = "METHOD_NOT_ALLOWED";
                statusCode = HttpStatus.METHOD_NOT_ALLOWED.value();

                HttpHeaders headers = new HttpHeaders();
                headers.set(HttpHeaders.ALLOW, String.join(", ", route.getAllowedMethods()));

                return error(HttpStatus.METHOD_NOT_ALLOWED, "HTTP method is not allowed for this route",
                        correlationId, headers);
            }

            // [completed] API key check: the key must exist and belong to the route's organization
            if(route.isApiKeyRequired()) {
                String presentedKey = request.getHeader(API_KEY_HEADER);
                Optional<GatewayApiKey> matchedKey = apiKeyRegistry.find(presentedKey);

                if(!matchedKey.isPresent() ||
                        !matchedKey.get().getOrganizationId().equals(route.getOrganizationId())) {
                    outcome = "UNAUTHORIZED";
                    statusCode = HttpStatus.UNAUTHORIZED.value();

                    String message = presentedKey == null || presentedKey.trim().isEmpty()
                            ? "Missing " + API_KEY_HEADER + " header" : "Invalid API key";
                    return error(HttpStatus.UNAUTHORIZED, message, correlationId, null);
                }
                apiKey = matchedKey.get();
            }

            // Checking Rate Limiting
            RateLimitResult rateLimit = rateLimitService.check(route, request.getRemoteAddr());

            policyHeaders = rateLimitHeaders(rateLimit);

            if(!rateLimit.isAllowed()) {
                rateLimited = true;
                outcome = "RATE_LIMITED";
                statusCode = HttpStatus.TOO_MANY_REQUESTS.value();

                policyHeaders.set(HttpHeaders.RETRY_AFTER,
                        String.valueOf(rateLimit.getRetryAfterSeconds()));

                return error(HttpStatus.TOO_MANY_REQUESTS, "Rate limit exceeded",
                        correlationId, policyHeaders);
            }

            // [completed] read the body once: it is needed for the idempotency fingerprint and for forwarding
            byte[] body = readBody(request);

            // Idempotency Check
            String fingerprint = null;
            String idempotencyKey = request.getHeader(IDEMPOTENCY_KEY_HEADER);

            if(route.isIdempotencyEnabled() && "POST".equals(request.getMethod()) &&
                    idempotencyKey != null && !idempotencyKey.trim().isEmpty()) {

                if(idempotencyKey.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
                    throw new GatewayPolicyException(HttpStatus.BAD_REQUEST,
                            IDEMPOTENCY_KEY_HEADER + " must be at most " + MAX_IDEMPOTENCY_KEY_LENGTH + " characters",
                            "BAD_REQUEST");
                }

                fingerprint = IdempotencyService.fingerprint(request.getMethod(), request.getRequestURI(),
                        request.getQueryString(), body);
                reservation = idempotencyService.reserve(route, idempotencyKey.trim(), fingerprint);

                switch(reservation.outcome()) {
                    case REPLAY:
                        outcome = "IDEMPOTENT_REPLAY";
                        IdempotencyRecord stored = reservation.storedResponse();
                        statusCode = stored.getStatus();
                        reservation = null;

                        HttpHeaders replayHeaders = toHttpHeaders(stored.getHeaders());
                        copyHeaders(policyHeaders, replayHeaders);
                        replayHeaders.set("Idempotent-Replayed", "true");
                        replayHeaders.set("X-Correlation-ID", correlationId);
                        return ResponseEntity.status(statusCode).headers(replayHeaders).body(stored.getBody());

                    case IN_PROGRESS:
                        reservation = null;
                        throw new GatewayPolicyException(HttpStatus.CONFLICT,
                                "A request with this Idempotency-Key is still being processed",
                                "IDEMPOTENCY_IN_PROGRESS");

                    case KEY_REUSED:
                        reservation = null;
                        throw new GatewayPolicyException(HttpStatus.valueOf(422),
                                "This Idempotency-Key was already used for a different request",
                                "IDEMPOTENCY_KEY_REUSED");

                    case UNAVAILABLE:
                        reservation = null;
                        break;

                    case ACQUIRED:
                    default:
                        break;
                }
            }

            // [completed] forward the request to the target service
            TargetResponse target = forward(request, compiledRoute, body, correlationId);
            targetDurationMs = target.durationMs();
            outcome = "FORWARDED";
            statusCode = target.status();

            if(reservation != null) {
                if(statusCode < 500) {
                    idempotencyService.complete(reservation, fingerprint, statusCode, target.headers(), target.body());
                }
                else {
                    idempotencyService.release(reservation);
                }
                reservation = null;
            }

            HttpHeaders responseHeaders = toHttpHeaders(target.headers());
            copyHeaders(policyHeaders, responseHeaders);
            responseHeaders.set("X-Correlation-ID", correlationId);
            return ResponseEntity.status(statusCode).headers(responseHeaders).body(target.body());
        }
        catch(GatewayPolicyException exception) {
            outcome = exception.getOutcome();
            statusCode = exception.getStatus().value();
            return error(exception.getStatus(), exception.getMessage(), correlationId, policyHeaders);
        }
        catch(RuntimeException exception) {
            log.error("Unexpected gateway error for {} {}", request.getMethod(), request.getRequestURI(), exception);
            outcome = "TARGET_ERROR";
            statusCode = HttpStatus.INTERNAL_SERVER_ERROR.value();
            return error(HttpStatus.INTERNAL_SERVER_ERROR, "The gateway could not process this request",
                    correlationId, null);
        }
        finally {
            // [completed] a failed request must not keep its idempotency key locked
            if(reservation != null) {
                idempotencyService.release(reservation);
            }

            // [completed] every request, successful or not, becomes one analytics event
            accessEventPublisher.publish(new AccessEvent(UUID.randomUUID().toString(), correlationId,
                    route == null ? null : route.getOrganizationId(),
                    route == null ? null : route.getRouteId(),
                    apiKey == null ? null : apiKey.getId(),
                    apiKey == null ? null : apiKey.getKeyPrefix(),
                    request.getMethod(), request.getRequestURI(), statusCode, outcome, rateLimited,
                    (System.nanoTime() - startedAt) / 1_000_000, targetDurationMs,
                    request.getRemoteAddr(), Instant.now()));
        }
    }

    /**
     * [completed] Sends the request to targetBaseUrl + targetPathPrefix + the rest of the path,
     * applies the route's header rules in both directions and enforces responseTimeoutMs.
     */
    private TargetResponse forward(HttpServletRequest request, CompiledRoute compiledRoute,
                                   byte[] body, String correlationId) {
        GatewayRoute route = compiledRoute.getGatewayRoute();

        URI targetUri = TargetUrlBuilder.build(route,
                remainingPath(request.getRequestURI(), compiledRoute.getSourcePathPrefix()),
                request.getQueryString());

        Map<String, List<String>> headers = HeaderTransformer.newHeaders();
        Enumeration<String> names = request.getHeaderNames();
        while(names.hasMoreElements()) {
            String name = names.nextElement();
            // The API key is for the gateway only; the target service never sees it.
            if(HeaderTransformer.isHopByHop(name) || API_KEY_HEADER.equalsIgnoreCase(name)) {
                continue;
            }
            headers.put(name, Collections.list(request.getHeaders(name)));
        }

        HeaderTransformer.applyRules(headers, route.getHeaderRules(), "REQUEST");

        headers.put("X-Correlation-ID", List.of(correlationId));
        headers.put("X-Forwarded-For", List.of(forwardedFor(request)));
        headers.put("X-Forwarded-Proto", List.of(request.getScheme()));
        if(request.getHeader("Host") != null) {
            headers.put("X-Forwarded-Host", List.of(request.getHeader("Host")));
        }
        headers.put("X-RouteWarden-Organization-Id", List.of(String.valueOf(route.getOrganizationId())));
        headers.put("X-RouteWarden-Route-Id", List.of(route.getRouteId()));

        HttpRequest.Builder builder = HttpRequest.newBuilder(targetUri)
                .timeout(Duration.ofMillis(route.getResponseTimeoutMs()))
                .method(request.getMethod(), body.length == 0
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofByteArray(body));

        headers.forEach((name, values) -> {
            for(String value : values) {
                try {
                    builder.header(name, value);
                }
                catch(IllegalArgumentException exception) {
                    log.debug("Not forwarding header {}: {}", name, exception.getMessage());
                }
            }
        });

        long sentAt = System.nanoTime();
        try {
            HttpResponse<byte[]> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());

            Map<String, List<String>> responseHeaders = HeaderTransformer.newHeaders();
            response.headers().map().forEach((name, values) -> {
                if(!name.startsWith(":") && !HeaderTransformer.isHopByHop(name)) {
                    responseHeaders.put(name, new ArrayList<String>(values));
                }
            });
            HeaderTransformer.applyRules(responseHeaders, route.getHeaderRules(), "RESPONSE");

            return new TargetResponse(response.statusCode(), responseHeaders, response.body(),
                    (System.nanoTime() - sentAt) / 1_000_000);
        }
        catch(HttpConnectTimeoutException exception) {
            throw new GatewayPolicyException(HttpStatus.BAD_GATEWAY,
                    "Could not connect to the target service", "TARGET_UNAVAILABLE");
        }
        catch(HttpTimeoutException exception) {
            throw new GatewayPolicyException(HttpStatus.GATEWAY_TIMEOUT,
                    "Target service did not respond within " + route.getResponseTimeoutMs() + " ms",
                    "TARGET_TIMEOUT");
        }
        catch(IOException exception) {
            log.warn("Target {} for route {} is unreachable: {}", targetUri, route.getRouteId(), exception.toString());
            throw new GatewayPolicyException(HttpStatus.BAD_GATEWAY,
                    "Could not reach the target service", "TARGET_UNAVAILABLE");
        }
        catch(InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new GatewayPolicyException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The gateway is shutting down", "TARGET_ERROR");
        }
    }

    private byte[] readBody(HttpServletRequest request) {
        if(request.getContentLengthLong() > MAX_BODY_BYTES) {
            throw payloadTooLarge();
        }
        try {
            byte[] body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
            if(body.length > MAX_BODY_BYTES) {
                throw payloadTooLarge();
            }
            return body;
        }
        catch(IOException exception) {
            throw new GatewayPolicyException(HttpStatus.BAD_REQUEST, "Could not read the request body", "BAD_REQUEST");
        }
    }

    private GatewayPolicyException payloadTooLarge() {
        return new GatewayPolicyException(HttpStatus.CONTENT_TOO_LARGE,
                "Request body is larger than " + (MAX_BODY_BYTES / (1024 * 1024)) + " MB", "PAYLOAD_TOO_LARGE");
    }

    /** "/foodfast/orders/42" with source prefix "/foodfast/orders" -> "/42". */
    private String remainingPath(String requestUri, String sourcePathPrefix) {
        if(sourcePathPrefix != null && requestUri.startsWith(sourcePathPrefix)) {
            return requestUri.substring(sourcePathPrefix.length());
        }
        return "";
    }

    private String forwardedFor(HttpServletRequest request) {
        String existing = request.getHeader("X-Forwarded-For");
        return existing == null || existing.trim().isEmpty()
                ? request.getRemoteAddr() : existing + ", " + request.getRemoteAddr();
    }

    private HttpHeaders toHttpHeaders(Map<String, List<String>> source) {
        HttpHeaders headers = new HttpHeaders();
        if(source != null) {
            source.forEach((name, values) -> {
                for(String value : values) {
                    headers.add(name, value);
                }
            });
        }
        return headers;
    }

    private void copyHeaders(HttpHeaders from, HttpHeaders to) {
        from.forEach((name, values) -> {
            to.remove(name);
            for(String value : values) {
                to.add(name, value);
            }
        });
    }

    private String correlationId(HttpServletRequest request) {
        String correlationId = request.getHeader("X-Correlation-ID");

        if(correlationId == null || correlationId.trim().isEmpty()) {
            return UUID.randomUUID().toString();
        }
        return correlationId;
    }

    private HttpHeaders rateLimitHeaders(RateLimitResult result) {
        HttpHeaders headers = new HttpHeaders();
        if(result.getLimit() > 0) {
            headers.set("X-RateLimit-Limit", String.valueOf(result.getLimit()));
            headers.set("X-RateLimit-Remaining", String.valueOf(result.getRemaining()));
        }
        return headers;
    }

    private ResponseEntity<byte[]> error(HttpStatus status,
                                         String message,
                                         String correlationId,
                                         HttpHeaders additionalHeaders) {

        GatewayErrorResponse response = new GatewayErrorResponse(status.value(), message,
                correlationId, LocalDateTime.now());

        HttpHeaders headers = additionalHeaders == null ? new HttpHeaders() : additionalHeaders;

        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Correlation-ID", correlationId);

        return ResponseEntity.status(status).headers(headers)
                .body(objectMapper.writeValueAsString(response).getBytes(StandardCharsets.UTF_8));
    }

    /** [completed] The target service's answer, before it is turned into a ResponseEntity. */
    private record TargetResponse(int status, Map<String, List<String>> headers, byte[] body, long durationMs) {
    }
}
