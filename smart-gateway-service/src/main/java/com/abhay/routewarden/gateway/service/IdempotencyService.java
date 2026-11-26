package com.abhay.routewarden.gateway.service;

import com.abhay.routewarden.gateway.dto.GatewayRoute;
import com.abhay.routewarden.gateway.dto.IdempotencyRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Makes retries of POST requests safe on routes with idempotencyEnabled.
 *
 * The client sends "Idempotency-Key: <unique id>". The first time, an IN_PROGRESS marker is
 * stored in Redis with SET NX (only one request can win), the request is forwarded, and the
 * backend's response is saved. A retry with the same key gets the saved response and the
 * backend is NOT called again, so for example an order is never placed twice.
 */
@Service
public class IdempotencyService {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyService.class);

    /** How long a key stays locked while the backend handles the first request. */
    private static final Duration IN_PROGRESS_TTL = Duration.ofMinutes(2);
    /** How long a finished response can be replayed. */
    private static final Duration COMPLETED_TTL = Duration.ofHours(24);

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public IdempotencyService(StringRedisTemplate redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public Reservation reserve(GatewayRoute route, String idempotencyKey, String fingerprint) {
        String redisKey = "gateway:idempotency:" + route.getOrganizationId() + ":" + route.getRouteId()
                + ":" + idempotencyKey;
        try {
            IdempotencyRecord marker = new IdempotencyRecord(IdempotencyRecord.IN_PROGRESS, fingerprint, 0, null, null);
            Boolean acquired = redisTemplate.opsForValue()
                    .setIfAbsent(redisKey, objectMapper.writeValueAsString(marker), IN_PROGRESS_TTL);
            if(Boolean.TRUE.equals(acquired)) {
                return new Reservation(Outcome.ACQUIRED, redisKey, null);
            }

            String stored = redisTemplate.opsForValue().get(redisKey);
            if(stored == null) {
                // The old entry expired between our two calls; ask the client to retry.
                return new Reservation(Outcome.IN_PROGRESS, redisKey, null);
            }

            IdempotencyRecord existing = objectMapper.readValue(stored, IdempotencyRecord.class);
            if(!fingerprint.equals(existing.getFingerprint())) {
                return new Reservation(Outcome.KEY_REUSED, redisKey, null);
            }
            if(IdempotencyRecord.COMPLETED.equals(existing.getState())) {
                return new Reservation(Outcome.REPLAY, redisKey, existing);
            }
            return new Reservation(Outcome.IN_PROGRESS, redisKey, null);
        }
        catch(RuntimeException exception) {
            log.warn("Idempotency check skipped: Redis is unavailable ({})", exception.getMessage());
            return new Reservation(Outcome.UNAVAILABLE, redisKey, null);
        }
    }

    public void complete(Reservation reservation, String fingerprint, int status,
                         Map<String, List<String>> headers, byte[] body) {
        try {
            IdempotencyRecord record = new IdempotencyRecord(IdempotencyRecord.COMPLETED, fingerprint,
                    status, headers, body);
            redisTemplate.opsForValue().set(reservation.redisKey(),
                    objectMapper.writeValueAsString(record), COMPLETED_TTL);
        }
        catch(RuntimeException exception) {
            log.warn("Could not store idempotent response: {}", exception.getMessage());
        }
    }

    /** Forgets the key so the client can try again (used when the backend failed). */
    public void release(Reservation reservation) {
        try {
            redisTemplate.delete(reservation.redisKey());
        }
        catch(RuntimeException exception) {
            log.warn("Could not release idempotency key: {}", exception.getMessage());
        }
    }

    /** Hash of method + path + query + body: the same key may only be reused for the same request. */
    public static String fingerprint(String method, String path, String query, byte[] body) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update((method + " " + path + "?" + (query == null ? "" : query) + "\n")
                    .getBytes(StandardCharsets.UTF_8));
            digest.update(body);
            return HexFormat.of().formatHex(digest.digest());
        }
        catch(NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    public enum Outcome {
        /** First request with this key: forward it. */
        ACQUIRED,
        /** Same request already finished: return the stored response. */
        REPLAY,
        /** Same key is still being processed by another request. */
        IN_PROGRESS,
        /** Same key was already used for a different request body or path. */
        KEY_REUSED,
        /** Redis is down: forward without idempotency protection. */
        UNAVAILABLE
    }

    public record Reservation(Outcome outcome, String redisKey, IdempotencyRecord storedResponse) {
    }
}
