package com.abhay.routewarden.analytics.dto.responseDto;

import com.abhay.routewarden.analytics.document.AccessEventDocument;

import java.time.Instant;

public record AccessEventResponse(
        String eventId,
        String correlationId,
        Long organizationId,
        String routeId,
        String apiKeyPrefix,
        String method,
        String path,
        int statusCode,
        String outcome,
        long durationMs,
        Long targetDurationMs,
        String clientIp,
        Instant timestamp) {

    public static AccessEventResponse from(AccessEventDocument document) {
        return new AccessEventResponse(document.getId(), document.getCorrelationId(),
                document.getOrganizationId(), document.getRouteId(), document.getApiKeyPrefix(),
                document.getMethod(), document.getPath(), document.getStatusCode(), document.getOutcome(),
                document.getDurationMs(), document.getTargetDurationMs(), document.getClientIp(),
                document.getTimestamp());
    }
}
