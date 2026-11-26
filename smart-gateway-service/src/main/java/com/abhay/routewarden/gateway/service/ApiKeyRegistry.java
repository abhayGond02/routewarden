package com.abhay.routewarden.gateway.service;

import com.abhay.routewarden.gateway.dto.GatewayApiKey;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * In-memory copy of the active API keys, looked up by SHA-256 hash.
 * Works like {@link RouteRegistry}: every refresh swaps in a new immutable map.
 */
@Service
public class ApiKeyRegistry {

    private final AtomicReference<Map<String, GatewayApiKey>> keysByHash =
            new AtomicReference<Map<String, GatewayApiKey>>(Collections.<String, GatewayApiKey>emptyMap());

    public void replaceAll(List<GatewayApiKey> apiKeys) {
        Map<String, GatewayApiKey> keys = new HashMap<String, GatewayApiKey>();
        if(apiKeys != null) {
            for(GatewayApiKey key : apiKeys) {
                keys.put(key.getKeyHash(), key);
            }
        }
        keysByHash.set(Collections.unmodifiableMap(keys));
    }

    /** Finds the key a client sent in the X-API-Key header, if it is active. */
    public Optional<GatewayApiKey> find(String plainKey) {
        if(plainKey == null || plainKey.trim().isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(keysByHash.get().get(sha256Hex(plainKey.trim())));
    }

    public int size() {
        return keysByHash.get().size();
    }

    static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        }
        catch(NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }
}
