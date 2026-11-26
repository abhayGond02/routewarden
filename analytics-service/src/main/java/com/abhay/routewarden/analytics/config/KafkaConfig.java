package com.abhay.routewarden.analytics.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class KafkaConfig {

    /**
     * If saving an event fails (for example MongoDB is down), retry the same event every
     * 5 seconds until it works, instead of skipping it. Events are never lost: Kafka keeps
     * them until analytics has stored them. (Unreadable messages are skipped in the consumer
     * itself, so they cannot block the topic forever.)
     */
    @Bean
    public CommonErrorHandler kafkaErrorHandler() {
        return new DefaultErrorHandler(new FixedBackOff(5000L, FixedBackOff.UNLIMITED_ATTEMPTS));
    }
}
