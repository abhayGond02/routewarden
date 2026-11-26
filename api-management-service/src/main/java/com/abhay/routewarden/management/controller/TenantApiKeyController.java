package com.abhay.routewarden.management.controller;

import com.abhay.routewarden.management.dto.requestDto.ApiKeyRequest;
import com.abhay.routewarden.management.dto.responseDto.ApiKeyResponse;
import com.abhay.routewarden.management.service.ApiKeyService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/tenant/api-keys")
public class TenantApiKeyController {

    private final ApiKeyService apiKeyService;

    public TenantApiKeyController(ApiKeyService apiKeyService) {
        this.apiKeyService = apiKeyService;
    }

    /** Creates a key. The response is the only time the full key is returned. */
    @PostMapping
    public ResponseEntity<ApiKeyResponse> create(@Valid @RequestBody ApiKeyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(apiKeyService.create(request));
    }

    @GetMapping
    public ResponseEntity<List<ApiKeyResponse>> findAll() {
        return ResponseEntity.ok(apiKeyService.findAllForTenant());
    }

    /** Revokes a key. The gateway stops accepting it as soon as it receives the change event. */
    @DeleteMapping("/{id}")
    public ResponseEntity<ApiKeyResponse> revoke(@PathVariable Long id) {
        return ResponseEntity.ok(apiKeyService.revoke(id));
    }
}
