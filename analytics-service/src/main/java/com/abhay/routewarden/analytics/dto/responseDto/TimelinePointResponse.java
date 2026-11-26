package com.abhay.routewarden.analytics.dto.responseDto;

import java.time.Instant;

/** Requests (and how many of them failed with status >= 400) in one minute. */
public record TimelinePointResponse(Instant minute, long requests, long errors) {
}
