package com.abhay.routewarden.management.dto.responseDto;

import com.abhay.routewarden.management.entity.ApiKey;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.LocalDateTime;

/**
 * Safe view of an API key: never contains the key itself, only its prefix.
 * The plain key is returned once, in {@code apiKey}, when it is created.
 */
@Getter
@AllArgsConstructor
public class ApiKeyResponse {

    private Long id;
    private Long organizationId;
    private String name;
    private String keyPrefix;
    private boolean active;
    private LocalDateTime createdAt;
    private LocalDateTime revokedAt;
    private String apiKey;

    public static ApiKeyResponse from(ApiKey key) {
        return withSecret(key, null);
    }

    public static ApiKeyResponse withSecret(ApiKey key, String plainKey) {
        return new ApiKeyResponse(key.getId(), key.getOrganization().getId(), key.getName(),
                key.getKeyPrefix(), key.isActive(), key.getCreatedAt(), key.getRevokedAt(), plainKey);
    }
}
