package com.abhay.routewarden.gateway.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** An active API key as downloaded from API Management (hash only, never the key itself). */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class GatewayApiKey {

    private Long id;
    private Long organizationId;
    private String keyPrefix;
    private String keyHash;
}
