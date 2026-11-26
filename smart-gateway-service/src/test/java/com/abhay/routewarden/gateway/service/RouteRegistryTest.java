package com.abhay.routewarden.gateway.service;

import com.abhay.routewarden.gateway.dto.GatewayRoute;
import com.abhay.routewarden.gateway.model.CompiledRoute;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class RouteRegistryTest {

    private final RouteRegistry registry = new RouteRegistry();

    @Test
    void findsRouteByWildcardPattern() {
        registry.replaceAll(List.of(route("orders", "/shop/orders/**")));

        Optional<CompiledRoute> match = registry.find("/shop/orders/42/items");

        assertThat(match).isPresent();
        assertThat(match.get().getGatewayRoute().getRouteId()).isEqualTo("orders");
        assertThat(match.get().getSourcePathPrefix()).isEqualTo("/shop/orders");
    }

    @Test
    void mostSpecificPatternWins() {
        registry.replaceAll(List.of(route("all-orders", "/shop/orders/**"), route("special", "/shop/orders/special")));

        assertThat(registry.find("/shop/orders/special").get().getGatewayRoute().getRouteId()).isEqualTo("special");
        assertThat(registry.find("/shop/orders/1").get().getGatewayRoute().getRouteId()).isEqualTo("all-orders");
    }

    @Test
    void unknownPathHasNoRoute() {
        registry.replaceAll(List.of(route("orders", "/shop/orders/**")));

        assertThat(registry.find("/other/orders/1")).isEmpty();
        assertThat(registry.find("/shop")).isEmpty();
    }

    @Test
    void replaceAllSwapsTheWholeConfiguration() {
        registry.replaceAll(List.of(route("orders", "/shop/orders/**")));
        registry.replaceAll(List.of(route("menu", "/shop/menu/**")));

        assertThat(registry.find("/shop/orders/1")).isEmpty();
        assertThat(registry.find("/shop/menu/1")).isPresent();
    }

    static GatewayRoute route(String routeId, String pathPattern) {
        GatewayRoute route = new GatewayRoute();
        route.setOrganizationId(1L);
        route.setRouteId(routeId);
        route.setPathPattern(pathPattern);
        route.setActive(true);
        return route;
    }
}
