package com.abhay.routewarden.gateway.client;

import com.abhay.routewarden.gateway.dto.GatewayApiKey;
import com.abhay.routewarden.gateway.dto.GatewayRoute;
import com.abhay.routewarden.gateway.dto.LoginRequest;
import com.abhay.routewarden.gateway.dto.LoginResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.util.List;

/**
 * Talks to API Management as the GATEWAY_SERVICE account: logs in, keeps the JWT
 * until shortly before it expires, and downloads routes and API keys.
 */
@Component
public class ManagementApiClient {

    private final RestClient restClient;
    private final String username;
    private final String password;
    private String token;
    private Instant expiresAt;

    public ManagementApiClient(@Value("${management.api.base-url}") String baseUrl,
                               @Value("${management.api.username}") String username,
                               @Value("${management.api.password}") String password) {
        this.restClient = RestClient.builder().baseUrl(baseUrl).build();
        this.username = username;
        this.password = password;
    }

    public List<GatewayRoute> fetchActiveRoutes() {
        return get("/api/gateway/routes", new ParameterizedTypeReference<List<GatewayRoute>>() { });
    }

    public List<GatewayApiKey> fetchActiveApiKeys() {
        return get("/api/gateway/api-keys", new ParameterizedTypeReference<List<GatewayApiKey>>() { });
    }

    private <T> List<T> get(String uri, ParameterizedTypeReference<List<T>> type) {
        ensureToken();
        try {
            return request(uri, type);
        }
        catch(HttpClientErrorException exception) {
            if(exception.getStatusCode() != HttpStatus.UNAUTHORIZED) {
                throw exception;
            }
            // The token was rejected (for example API Management restarted): log in again once.
            authenticate();
            return request(uri, type);
        }
    }

    private synchronized void ensureToken() {
        if(token == null || expiresAt == null ||
                Instant.now().plusSeconds(30).isAfter(expiresAt)) {
            authenticate();
        }
    }

    private synchronized void authenticate() {
        LoginResponse response = restClient.post()
                .uri("/api/auth/login")
                .body(new LoginRequest(username, password))
                .retrieve()
                .body(LoginResponse.class);

        if(response == null || response.getToken() == null ||
                !"GATEWAY_SERVICE".equals(response.getRole())) {
            throw new IllegalStateException("API Management did not return a GATEWAY_SERVICE token");
        }

        token = response.getToken();
        expiresAt = Instant.now().plusSeconds(response.getExpiresInSeconds());
    }

    private <T> List<T> request(String uri, ParameterizedTypeReference<List<T>> type) {
        List<T> body = restClient.get()
                .uri(uri)
                .header("Authorization", "Bearer " + token)
                .retrieve()
                .body(type);
        return body == null ? List.of() : body;
    }
}
