package com.abhay.routewarden.analytics.event;

import com.abhay.routewarden.analytics.document.AccessEventDocument;
import com.abhay.routewarden.analytics.dto.AccessEventMessage;
import com.abhay.routewarden.analytics.repository.AccessEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Reads access events from Kafka and stores them in MongoDB.
 *
 * Kafka guarantees "at least once" delivery: after a crash the same event can arrive again.
 * Because the document id is the event id, a repeated event replaces itself instead of
 * creating a duplicate.
 */
@Component
public class AccessEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(AccessEventConsumer.class);

    private final AccessEventRepository repository;
    private final ObjectMapper objectMapper;

    public AccessEventConsumer(AccessEventRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${gateway.kafka.access-topic}", groupId = "${analytics.kafka.group}")
    public void consume(String payload) {
        AccessEventMessage message;
        try {
            message = objectMapper.readValue(payload, AccessEventMessage.class);
        }
        catch(JacksonException exception) {
            // A broken message is skipped; retrying it would fail forever and block the topic.
            log.warn("Skipping unreadable access event: {}", exception.getOriginalMessage());
            return;
        }

        if(message.getEventId() == null || message.getTimestamp() == null) {
            log.warn("Skipping access event without eventId or timestamp");
            return;
        }

        repository.save(toDocument(message));
    }

    private AccessEventDocument toDocument(AccessEventMessage message) {
        AccessEventDocument document = new AccessEventDocument();
        document.setId(message.getEventId());
        document.setCorrelationId(message.getCorrelationId());
        document.setOrganizationId(message.getOrganizationId());
        document.setRouteId(message.getRouteId());
        document.setApiKeyId(message.getApiKeyId());
        document.setApiKeyPrefix(message.getApiKeyPrefix());
        document.setMethod(message.getMethod());
        document.setPath(message.getPath());
        document.setStatusCode(message.getStatusCode());
        document.setOutcome(message.getOutcome());
        document.setRateLimited(message.isRateLimited());
        document.setDurationMs(message.getDurationMs());
        document.setTargetDurationMs(message.getTargetDurationMs());
        document.setClientIp(message.getClientIp());
        document.setTimestamp(message.getTimestamp());
        document.setMinuteBucket(message.getTimestamp().truncatedTo(ChronoUnit.MINUTES));
        document.setReceivedAt(Instant.now());
        return document;
    }
}
