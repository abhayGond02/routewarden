package com.abhay.routewarden.analytics.service;

import com.abhay.routewarden.analytics.exception.ApiException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnalyticsScopeTest {

    private final AnalyticsScope scope = new AnalyticsScope();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void tenantAlwaysSeesOnlyTheirOwnOrganization() {
        authenticate("TENANT_ADMIN", 7L);

        assertThat(scope.resolveOrganizationId(null)).isEqualTo(7L);
        assertThat(scope.resolveOrganizationId(7L)).isEqualTo(7L);
        assertThatThrownBy(() -> scope.resolveOrganizationId(8L)).isInstanceOf(ApiException.class);
    }

    @Test
    void platformAdminMayChooseAnyOrganizationOrAll() {
        authenticate("PLATFORM_ADMIN", null);

        assertThat(scope.resolveOrganizationId(null)).isNull();
        assertThat(scope.resolveOrganizationId(8L)).isEqualTo(8L);
    }

    @Test
    void gatewayServiceAccountCannotReadAnalytics() {
        authenticate("GATEWAY_SERVICE", null);

        assertThatThrownBy(() -> scope.resolveOrganizationId(null)).isInstanceOf(ApiException.class);
    }

    private static void authenticate(String role, Long organizationId) {
        Jwt.Builder jwt = Jwt.withTokenValue("token").header("alg", "HS256")
                .subject("user").claim("role", role)
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60));
        if(organizationId != null) {
            jwt.claim("organizationId", organizationId);
        }
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt.build()));
    }
}
