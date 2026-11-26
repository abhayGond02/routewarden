package com.abhay.routewarden.analytics.service;

import com.abhay.routewarden.analytics.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/**
 * Decides which organization's data the caller may see (tenant isolation).
 *
 *   PLATFORM_ADMIN: any organization; organizationId = null means "all organizations".
 *   TENANT_ADMIN:   only the organization in their token, whatever they ask for.
 */
@Component
public class AnalyticsScope {

    public Long resolveOrganizationId(Long requestedOrganizationId) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if(!(authentication instanceof JwtAuthenticationToken token)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "A management token is required");
        }

        String role = token.getToken().getClaimAsString("role");

        if("PLATFORM_ADMIN".equals(role)) {
            return requestedOrganizationId;
        }

        if("TENANT_ADMIN".equals(role)) {
            Object claim = token.getToken().getClaim("organizationId");
            if(!(claim instanceof Number number)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "Tenant identity is missing");
            }
            Long organizationId = number.longValue();
            if(requestedOrganizationId != null && !requestedOrganizationId.equals(organizationId)) {
                throw new ApiException(HttpStatus.FORBIDDEN, "You can only view your own organization's analytics");
            }
            return organizationId;
        }

        throw new ApiException(HttpStatus.FORBIDDEN, "This role cannot view analytics");
    }
}
