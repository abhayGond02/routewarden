package com.abhay.routewarden.management.service;

import com.abhay.routewarden.management.dto.requestDto.ApiKeyRequest;
import com.abhay.routewarden.management.dto.responseDto.ApiKeyResponse;
import com.abhay.routewarden.management.dto.responseDto.GatewayApiKeyResponse;
import com.abhay.routewarden.management.entity.ApiKey;
import com.abhay.routewarden.management.entity.Organization;
import com.abhay.routewarden.management.entity.OrganizationStatus;
import com.abhay.routewarden.management.event.GatewayConfigurationEventService;
import com.abhay.routewarden.management.exception.ApiException;
import com.abhay.routewarden.management.repository.ApiKeyRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;

/**
 * Creates, lists and revokes the API keys an organization's client applications use
 * to call its routes through the gateway.
 *
 * Keys look like "gk_" + 32 random characters. They are random enough that a fast
 * SHA-256 hash is safe to store (unlike user passwords, which need BCrypt).
 */
@Service
public class ApiKeyService {

    static final String KEY_PREFIX = "gk_";
    private static final int RANDOM_BYTES = 24;
    private static final int VISIBLE_PREFIX_LENGTH = KEY_PREFIX.length() + 8;
    private static final int MAX_ACTIVE_KEYS_PER_ORGANIZATION = 10;

    private final ApiKeyRepository apiKeyRepository;
    private final TenantContext tenantContext;
    private final AuditService auditService;
    private final GatewayConfigurationEventService configurationEventService;
    private final SecureRandom secureRandom = new SecureRandom();

    public ApiKeyService(ApiKeyRepository apiKeyRepository, TenantContext tenantContext,
                         AuditService auditService,
                         GatewayConfigurationEventService configurationEventService) {
        this.apiKeyRepository = apiKeyRepository;
        this.tenantContext = tenantContext;
        this.auditService = auditService;
        this.configurationEventService = configurationEventService;
    }

    @Transactional
    public ApiKeyResponse create(ApiKeyRequest request) {
        long startedAt = System.nanoTime();
        Organization organization = tenantContext.getOrganization();

        if(apiKeyRepository.countByOrganizationIdAndActiveTrue(organization.getId())
                >= MAX_ACTIVE_KEYS_PER_ORGANIZATION) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "An organization can have at most "
                    + MAX_ACTIVE_KEYS_PER_ORGANIZATION + " active API keys. Revoke an old key first.");
        }

        String plainKey = generateKey();

        ApiKey key = new ApiKey();
        key.setOrganization(organization);
        key.setName(request.getName().trim());
        key.setKeyPrefix(plainKey.substring(0, VISIBLE_PREFIX_LENGTH));
        key.setKeyHash(sha256Hex(plainKey));
        key.setActive(true);
        key.setCreatedAt(LocalDateTime.now());
        apiKeyRepository.save(key);

        auditService.record(organization, "CREATE_API_KEY", "API_KEY", key.getKeyPrefix(), startedAt,
                "API key '" + key.getName() + "' created");

        configurationEventService.publish("API_KEY_CREATED", organization.getId(), null, null);

        return ApiKeyResponse.withSecret(key, plainKey);
    }

    @Transactional(readOnly = true)
    public List<ApiKeyResponse> findAllForTenant() {
        Organization organization = tenantContext.getOrganization();
        List<ApiKeyResponse> response = new ArrayList<ApiKeyResponse>();
        for(ApiKey key : apiKeyRepository.findAllByOrganizationIdOrderByCreatedAtDesc(organization.getId())) {
            response.add(ApiKeyResponse.from(key));
        }
        return response;
    }

    @Transactional
    public ApiKeyResponse revoke(Long id) {
        long startedAt = System.nanoTime();
        Organization organization = tenantContext.getOrganization();

        ApiKey key = apiKeyRepository.findByIdAndOrganizationId(id, organization.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "API key not found"));

        if(!key.isActive()) {
            return ApiKeyResponse.from(key);
        }

        key.setActive(false);
        key.setRevokedAt(LocalDateTime.now());

        auditService.record(organization, "REVOKE_API_KEY", "API_KEY", key.getKeyPrefix(), startedAt,
                "API key '" + key.getName() + "' revoked");

        configurationEventService.publish("API_KEY_REVOKED", organization.getId(), null, null);

        return ApiKeyResponse.from(key);
    }

    @Transactional(readOnly = true)
    public List<GatewayApiKeyResponse> findAllActiveForGateway() {
        List<GatewayApiKeyResponse> response = new ArrayList<GatewayApiKeyResponse>();
        for(ApiKey key : apiKeyRepository.findAllByActiveTrueAndOrganizationStatus(OrganizationStatus.ACTIVE)) {
            response.add(GatewayApiKeyResponse.from(key));
        }
        return response;
    }

    private String generateKey() {
        byte[] random = new byte[RANDOM_BYTES];
        secureRandom.nextBytes(random);
        return KEY_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    public static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        }
        catch(NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
