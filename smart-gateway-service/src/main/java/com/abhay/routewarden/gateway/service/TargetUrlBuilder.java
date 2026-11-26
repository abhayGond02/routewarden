package com.abhay.routewarden.gateway.service;

import com.abhay.routewarden.gateway.dto.GatewayRoute;

import java.net.URI;

/**
 * Builds the backend URL a request is forwarded to:
 *
 *   targetBaseUrl + targetPathPrefix + "/" + remainingPath + "?" + query
 *
 * Example: route {base "https://api.foodfast.com", prefix "/v1/orders"} and request
 * "/foodfast/orders/42?expand=items" (pattern "/foodfast/orders/**") become
 * "https://api.foodfast.com/v1/orders/42?expand=items".
 */
public final class TargetUrlBuilder {

    private TargetUrlBuilder() {
    }

    public static URI build(GatewayRoute route, String remainingPath, String queryString) {
        return build(route.getTargetBaseUrl(), route.getTargetPathPrefix(), remainingPath, queryString);
    }

    static URI build(String baseUrl, String pathPrefix, String remainingPath, String queryString) {
        String prefix = pathPrefix == null ? "" : stripTrailingSlash(pathPrefix);
        StringBuilder url = new StringBuilder(stripTrailingSlash(baseUrl)).append(prefix);

        String remaining = remainingPath == null ? "" : remainingPath;
        while(remaining.startsWith("/")) {
            remaining = remaining.substring(1);
        }

        if(!remaining.isEmpty()) {
            url.append('/').append(remaining);
        }
        else if(prefix.isEmpty()) {
            url.append('/');
        }

        if(queryString != null && !queryString.isEmpty()) {
            url.append('?').append(queryString);
        }
        return URI.create(url.toString());
    }

    private static String stripTrailingSlash(String value) {
        String result = value.trim();
        while(result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }
}
