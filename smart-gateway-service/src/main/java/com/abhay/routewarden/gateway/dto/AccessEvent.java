package com.abhay.routewarden.gateway.dto;

import java.time.Instant;

/**
 * One record per request handled by the gateway. Sent to Kafka; stored by analytics-service.
 *
 * outcome is one of: FORWARDED, ROUTE_NOT_FOUND, METHOD_NOT_ALLOWED, UNAUTHORIZED,
 * RATE_LIMITED, POLICY_UNAVAILABLE, PAYLOAD_TOO_LARGE, BAD_REQUEST, IDEMPOTENT_REPLAY,
 * IDEMPOTENCY_IN_PROGRESS, IDEMPOTENCY_KEY_REUSED, TARGET_TIMEOUT, TARGET_UNAVAILABLE,
 * TARGET_ERROR.
 */
public record AccessEvent(
        String eventId,
        String correlationId,
        Long organizationId,
        String routeId,
        Long apiKeyId,
        String apiKeyPrefix,
        String method,
        String path,
        int statusCode,
        String outcome,
        boolean rateLimited,
        long durationMs,
        Long targetDurationMs,
        String clientIp,
        Instant timestamp) {
}
