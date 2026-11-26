package com.abhay.routewarden.gateway.event;

import com.abhay.routewarden.gateway.dto.AccessEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Sends an {@link AccessEvent} to Kafka after each request.
 *
 * It runs @Async (on a background thread) so a slow or unavailable Kafka never delays the
 * API response: analytics is useful, but less important than serving traffic.
 */
@Component
public class AccessEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(AccessEventPublisher.class);
    private static final long WARNING_INTERVAL_MS = 60_000;

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final String topic;
    private final AtomicLong lastWarningAt = new AtomicLong();

    public AccessEventPublisher(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper,
                                @Value("${gateway.kafka.access-topic}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.topic = topic;
    }

    @Async
    public void publish(AccessEvent event) {
        // Same organization -> same partition, so one tenant's events stay in order.
        String key = event.organizationId() == null ? "unmatched" : String.valueOf(event.organizationId());
        try {
            kafkaTemplate.send(topic, key, objectMapper.writeValueAsString(event))
                    .whenComplete((result, exception) -> {
                        if(exception != null) {
                            warn(exception);
                        }
                    });
        }
        catch(RuntimeException exception) {
            warn(exception);
        }
    }

    // Log at most once a minute, so a Kafka outage doesn't flood the log on every request.
    private void warn(Throwable exception) {
        long now = System.currentTimeMillis();
        long last = lastWarningAt.get();
        if(now - last > WARNING_INTERVAL_MS && lastWarningAt.compareAndSet(last, now)) {
            log.warn("Access events are not reaching Kafka: {}", exception.getMessage());
        }
    }
}
