package com.abhay.routewarden.gateway.service;

import com.abhay.routewarden.gateway.dto.HeaderRule;
import org.springframework.util.LinkedCaseInsensitiveMap;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Header helpers for the proxy.
 *
 * HTTP header names are case-insensitive ("Content-Type" == "content-type"), so all header
 * maps here are {@link LinkedCaseInsensitiveMap}s.
 */
public final class HeaderTransformer {

    /**
     * Headers that describe a single network hop (one TCP connection) and must not be copied
     * from one side of the proxy to the other. Host and Content-Length are recalculated by
     * the HTTP client and the servlet container.
     */
    private static final Set<String> HOP_BY_HOP = Set.of(
            "connection", "keep-alive", "proxy-authenticate", "proxy-authorization", "te",
            "trailer", "trailers", "transfer-encoding", "upgrade", "host", "content-length", "expect");

    private HeaderTransformer() {
    }

    public static Map<String, List<String>> newHeaders() {
        return new LinkedCaseInsensitiveMap<List<String>>();
    }

    public static boolean isHopByHop(String headerName) {
        return HOP_BY_HOP.contains(headerName.toLowerCase(Locale.ROOT));
    }

    /**
     * Applies a route's header rules for one direction ("REQUEST" or "RESPONSE").
     * ADD sets the header to the configured value, replacing any value already there, so a
     * client cannot fake a header the backend trusts. REMOVE deletes the header.
     */
    public static void applyRules(Map<String, List<String>> headers, List<HeaderRule> rules, String direction) {
        if(rules == null) {
            return;
        }
        for(HeaderRule rule : rules) {
            if(!direction.equalsIgnoreCase(rule.getDirection())) {
                continue;
            }
            if("ADD".equalsIgnoreCase(rule.getAction())) {
                List<String> values = new ArrayList<String>();
                values.add(rule.getHeaderValue());
                headers.put(rule.getHeaderName(), values);
            }
            else if("REMOVE".equalsIgnoreCase(rule.getAction())) {
                headers.remove(rule.getHeaderName());
            }
        }
    }
}
