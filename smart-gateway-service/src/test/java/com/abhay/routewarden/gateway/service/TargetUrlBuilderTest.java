package com.abhay.routewarden.gateway.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TargetUrlBuilderTest {

    @Test
    void appendsRemainingPathAndQueryToPrefix() {
        assertThat(TargetUrlBuilder.build("https://api.foodfast.com", "/v1/orders", "/42/items", "expand=true"))
                .hasToString("https://api.foodfast.com/v1/orders/42/items?expand=true");
    }

    @Test
    void handlesTrailingAndMissingSlashes() {
        assertThat(TargetUrlBuilder.build("http://localhost:9090/", "/orders/", "42", null))
                .hasToString("http://localhost:9090/orders/42");
    }

    @Test
    void exactMatchGoesToThePrefixItself() {
        assertThat(TargetUrlBuilder.build("http://localhost:9090", "/orders", "", null))
                .hasToString("http://localhost:9090/orders");
    }

    @Test
    void rootPrefixForwardsTheRemainingPathOnly() {
        assertThat(TargetUrlBuilder.build("http://localhost:9090", "/", "/menu/today", "lang=en"))
                .hasToString("http://localhost:9090/menu/today?lang=en");
        assertThat(TargetUrlBuilder.build("http://localhost:9090", "/", "", null))
                .hasToString("http://localhost:9090/");
    }

    @Test
    void keepsEncodedCharactersAsTheyArrived() {
        assertThat(TargetUrlBuilder.build("http://localhost:9090", "/search", "/caf%C3%A9", "q=a%20b"))
                .hasToString("http://localhost:9090/search/caf%C3%A9?q=a%20b");
    }
}
