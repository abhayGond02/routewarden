package com.abhay.routewarden.analytics.dto.responseDto;

import java.time.Instant;
import java.util.Map;

/**
 * Totals for a time range. successRate is the share (0-100) of requests answered with
 * a status below 400. outcomes counts requests per gateway outcome (FORWARDED, RATE_LIMITED, ...).
 */
public record SummaryResponse(
        Long organizationId,
        Instant from,
        Instant to,
        long totalRequests,
        long successfulRequests,
        long clientErrors,
        long serverErrors,
        long rateLimitedRequests,
        double successRate,
        double averageDurationMs,
        long maxDurationMs,
        Map<String, Long> outcomes) {
}
