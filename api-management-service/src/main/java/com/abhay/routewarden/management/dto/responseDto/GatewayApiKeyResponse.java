package com.abhay.routewarden.management.dto.responseDto;

import com.abhay.routewarden.management.entity.ApiKey;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * What the gateway needs to verify a caller: the hash of the key and who owns it.
 */
@Getter
@AllArgsConstructor
public class GatewayApiKeyResponse {

    private Long id;
    private Long organizationId;
    private String keyPrefix;
    private String keyHash;

    public static GatewayApiKeyResponse from(ApiKey key) {
        return new GatewayApiKeyResponse(key.getId(), key.getOrganization().getId(),
                key.getKeyPrefix(), key.getKeyHash());
    }
}
