package com.abhay.routewarden.gateway.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;
import java.util.Map;

/**
 * What is stored in Redis for one Idempotency-Key: first an IN_PROGRESS marker while the
 * backend is working, then the COMPLETED response so retries can be answered from it.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class IdempotencyRecord {

    public static final String IN_PROGRESS = "IN_PROGRESS";
    public static final String COMPLETED = "COMPLETED";

    private String state;
    /** Hash of method + path + body, so the same key cannot be reused for a different request. */
    private String fingerprint;
    private int status;
    private Map<String, List<String>> headers;
    private byte[] body;
}
