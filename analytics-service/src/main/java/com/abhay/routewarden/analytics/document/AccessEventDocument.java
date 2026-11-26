package com.abhay.routewarden.analytics.document;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.Instant;

/**
 * One request handled by the gateway, as stored in MongoDB (collection "access_events").
 *
 * The id is the gateway's eventId, so if Kafka delivers the same event twice, saving it
 * again just overwrites the same document: the consumer is idempotent and nothing is
 * counted twice.
 */
@Document("access_events")
@Getter
@Setter
@NoArgsConstructor
public class AccessEventDocument {

    @Id
    private String id;

    private String correlationId;
    private Long organizationId;
    private String routeId;
    private Long apiKeyId;
    private String apiKeyPrefix;
    private String method;
    private String path;
    private int statusCode;
    private String outcome;
    private boolean rateLimited;
    private long durationMs;
    private Long targetDurationMs;
    private String clientIp;
    private Instant timestamp;

    /** timestamp rounded down to the minute; makes "requests per minute" charts a simple group-by. */
    private Instant minuteBucket;
    private Instant receivedAt;
}
