package janus.messaging.config.events;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "janus.events.kafka")
public record KafkaEventPublisherProperties(List<String> bootstrapServers, String topic, String schemaVersion) {

    public KafkaEventPublisherProperties {
        if (bootstrapServers == null || bootstrapServers.isEmpty()
                || bootstrapServers.stream().anyMatch(server -> server == null || server.isBlank())) {
            throw new InvalidConfigurationException("janus.events.kafka.bootstrap-servers must be configured");
        }
        bootstrapServers = List.copyOf(bootstrapServers);
        if (topic == null || topic.isBlank()) {
            throw new InvalidConfigurationException("janus.events.kafka.topic must be configured");
        }
        if (schemaVersion == null || schemaVersion.isBlank()) {
            throw new InvalidConfigurationException("janus.events.kafka.schema-version must be configured");
        }
    }
}
