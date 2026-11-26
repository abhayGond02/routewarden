package com.abhay.routewarden.gateway.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.annotation.EnableKafka;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableKafka
@EnableAsync
@EnableScheduling
public class KafkaConfig {

    @Bean
    public NewTopic gatewayConfigurationTopic(
            @Value("${gateway.kafka.configuration-topic}") String topic) {

        return TopicBuilder.name(topic).partitions(1).replicas(1).build();
    }

    /** Topic the gateway writes one event to per handled request; read by analytics-service. */
    @Bean
    public NewTopic gatewayAccessTopic(@Value("${gateway.kafka.access-topic}") String topic) {
        return TopicBuilder.name(topic).partitions(3).replicas(1).build();
    }
}
