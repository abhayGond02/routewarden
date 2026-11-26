package com.abhay.routewarden.analytics.controller;

import com.abhay.routewarden.analytics.dto.responseDto.AccessEventResponse;
import com.abhay.routewarden.analytics.dto.responseDto.RouteStatsResponse;
import com.abhay.routewarden.analytics.dto.responseDto.SummaryResponse;
import com.abhay.routewarden.analytics.dto.responseDto.TimelinePointResponse;
import com.abhay.routewarden.analytics.exception.ApiException;
import com.abhay.routewarden.analytics.service.AnalyticsScope;
import com.abhay.routewarden.analytics.service.AnalyticsService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Read-only usage statistics. Send a token from api-management-service:
 *   Authorization: Bearer <token from POST /api/auth/login>
 *
 * Time ranges use ISO-8601 instants (e.g. 2026-11-21T10:00:00Z). The default is the last 24 hours.
 */
@RestController
@RequestMapping("/api/analytics")
public class AnalyticsController {

    private static final Duration DEFAULT_RANGE = Duration.ofHours(24);
    private static final Duration MAX_RANGE = Duration.ofDays(31);

    private final AnalyticsService analyticsService;
    private final AnalyticsScope analyticsScope;

    public AnalyticsController(AnalyticsService analyticsService, AnalyticsScope analyticsScope) {
        this.analyticsService = analyticsService;
        this.analyticsScope = analyticsScope;
    }

    @GetMapping("/summary")
    public ResponseEntity<SummaryResponse> summary(
            @RequestParam(required = false) Long organizationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        Instant end = to == null ? Instant.now() : to;
        Instant start = start(from, end);
        return ResponseEntity.ok(analyticsService.summary(analyticsScope.resolveOrganizationId(organizationId),
                start, end));
    }

    @GetMapping("/routes")
    public ResponseEntity<List<RouteStatsResponse>> routes(
            @RequestParam(required = false) Long organizationId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        Instant end = to == null ? Instant.now() : to;
        Instant start = start(from, end);
        return ResponseEntity.ok(analyticsService.routes(analyticsScope.resolveOrganizationId(organizationId),
                start, end));
    }

    @GetMapping("/timeline")
    public ResponseEntity<List<TimelinePointResponse>> timeline(
            @RequestParam(required = false) Long organizationId,
            @RequestParam(defaultValue = "60") int minutes) {
        if(minutes < 1 || minutes > 1440) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "minutes must be between 1 and 1440");
        }
        return ResponseEntity.ok(analyticsService.timeline(analyticsScope.resolveOrganizationId(organizationId),
                minutes));
    }

    @GetMapping("/events")
    public ResponseEntity<List<AccessEventResponse>> events(
            @RequestParam(required = false) Long organizationId,
            @RequestParam(defaultValue = "50") int limit) {
        if(limit < 1 || limit > 200) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "limit must be between 1 and 200");
        }
        return ResponseEntity.ok(analyticsService.recentEvents(analyticsScope.resolveOrganizationId(organizationId),
                limit));
    }

    private Instant start(Instant from, Instant end) {
        Instant start = from == null ? end.minus(DEFAULT_RANGE) : from;
        if(!start.isBefore(end)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "from must be before to");
        }
        if(Duration.between(start, end).compareTo(MAX_RANGE) > 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "The time range can be at most 31 days");
        }
        return start;
    }
}
