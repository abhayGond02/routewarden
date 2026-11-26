package com.abhay.routewarden.analytics.dto.responseDto;

import java.time.LocalDateTime;

public record ErrorResponse(int status, String message, LocalDateTime timestamp) {
}
