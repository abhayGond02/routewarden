package com.abhay.routewarden.management.controller;

import com.abhay.routewarden.management.dto.responseDto.GatewayApiKeyResponse;
import com.abhay.routewarden.management.dto.responseDto.RouteResponse;
import com.abhay.routewarden.management.service.ApiKeyService;
import com.abhay.routewarden.management.service.RouteService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Endpoints used only by the smart gateway (role GATEWAY_SERVICE) to download
 * the configuration it enforces.
 */
@RestController
@RequestMapping("/api/gateway")
public class GatewayConfigurationController {

    private final RouteService routeService;
    private final ApiKeyService apiKeyService;

    public GatewayConfigurationController(RouteService routeService, ApiKeyService apiKeyService) {
        this.routeService = routeService;
        this.apiKeyService = apiKeyService;
    }

    @GetMapping("/routes")
    public ResponseEntity<List<RouteResponse>> getActiveRoutes() {
        return ResponseEntity.ok(routeService.findAllActiveForGateway());
    }

    @GetMapping("/api-keys")
    public ResponseEntity<List<GatewayApiKeyResponse>> getActiveApiKeys() {
        return ResponseEntity.ok(apiKeyService.findAllActiveForGateway());
    }
}
