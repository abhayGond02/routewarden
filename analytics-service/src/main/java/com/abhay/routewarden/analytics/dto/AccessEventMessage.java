package com.abhay.routewarden.analytics.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** The JSON message the gateway sends to Kafka (same fields as the gateway's AccessEvent). */
@Getter
@Setter
@NoArgsConstructor
public class AccessEventMessage {

    private String eventId;
    private String correlationId;
    private Long organizationId;
    private String routeId;
    private Long apiKeyId;
    private String apiKeyPrefix;
    private String method;
    private String path;
    private int statusCode;
    private String outcome;
    private boolean rateLimited;
    private long durationMs;
    private Long targetDurationMs;
    private String clientIp;
    private Instant timestamp;
}
