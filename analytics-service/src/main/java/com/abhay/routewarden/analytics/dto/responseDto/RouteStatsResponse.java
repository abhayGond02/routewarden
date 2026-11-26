package com.abhay.routewarden.analytics.dto.responseDto;

import java.time.Instant;

/** Usage of one route. errorRequests counts responses with status 400 or higher. */
public record RouteStatsResponse(
        Long organizationId,
        String routeId,
        long totalRequests,
        long errorRequests,
        long rateLimitedRequests,
        double averageDurationMs,
        long maxDurationMs,
        Instant lastRequestAt) {
}
