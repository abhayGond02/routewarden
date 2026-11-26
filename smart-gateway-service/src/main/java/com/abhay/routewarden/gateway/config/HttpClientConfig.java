package com.abhay.routewarden.gateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * The HTTP client used to forward requests to target services. One shared instance
 * keeps connections open and reuses them (connection pooling).
 */
@Configuration
public class HttpClientConfig {

    @Bean
    public HttpClient targetHttpClient(@Value("${gateway.target.connect-timeout-ms:3000}") long connectTimeoutMs) {
        return HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                // Redirects are passed back to the client, not followed by the gateway.
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }
}
