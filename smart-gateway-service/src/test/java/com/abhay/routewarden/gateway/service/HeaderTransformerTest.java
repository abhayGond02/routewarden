package com.abhay.routewarden.gateway.service;

import com.abhay.routewarden.gateway.dto.HeaderRule;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class HeaderTransformerTest {

    @Test
    void addReplacesAnyValueTheClientSentRegardlessOfCase() {
        Map<String, List<String>> headers = HeaderTransformer.newHeaders();
        headers.put("x-tenant", new ArrayList<>(List.of("attacker")));

        HeaderTransformer.applyRules(headers, List.of(rule("REQUEST", "ADD", "X-Tenant", "foodfast")), "REQUEST");

        assertThat(headers.get("X-TENANT")).containsExactly("foodfast");
        assertThat(headers).hasSize(1);
    }

    @Test
    void removeDeletesTheHeader() {
        Map<String, List<String>> headers = HeaderTransformer.newHeaders();
        headers.put("Server", new ArrayList<>(List.of("nginx")));

        HeaderTransformer.applyRules(headers, List.of(rule("RESPONSE", "REMOVE", "server", null)), "RESPONSE");

        assertThat(headers).isEmpty();
    }

    @Test
    void rulesOnlyApplyToTheirDirection() {
        Map<String, List<String>> headers = HeaderTransformer.newHeaders();

        HeaderTransformer.applyRules(headers, List.of(rule("RESPONSE", "ADD", "X-Powered-By", "RouteWarden")), "REQUEST");

        assertThat(headers).isEmpty();
    }

    @Test
    void hopByHopHeadersAreRecognised() {
        assertThat(HeaderTransformer.isHopByHop("Connection")).isTrue();
        assertThat(HeaderTransformer.isHopByHop("transfer-encoding")).isTrue();
        assertThat(HeaderTransformer.isHopByHop("Host")).isTrue();
        assertThat(HeaderTransformer.isHopByHop("Content-Type")).isFalse();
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
