package com.abhay.routewarden.gateway.event;

import com.abhay.routewarden.gateway.service.GatewayConfigurationLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Listens for "configuration changed" events from API Management and reloads routes and keys.
 *
 * Every gateway instance uses its own consumer group (see gateway.kafka.configuration-group),
 * so every instance receives every event. With a shared group, Kafka would deliver each event
 * to only one instance and the others would keep serving stale routes.
 */
@Component
public class ConfigurationEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(ConfigurationEventConsumer.class);

    private final GatewayConfigurationLoader configurationLoader;

    public ConfigurationEventConsumer(GatewayConfigurationLoader configurationLoader) {
        this.configurationLoader = configurationLoader;
    }

    @KafkaListener(topics = "${gateway.kafka.configuration-topic}",
            groupId = "${gateway.kafka.configuration-group}")
    public void configurationChanged(String event) {
        log.info("Gateway configuration notification received: {}", event);

        configurationLoader.refreshSafely();
    }
}
