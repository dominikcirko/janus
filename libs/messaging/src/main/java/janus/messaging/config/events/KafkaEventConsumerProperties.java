package janus.messaging.config.events;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

@ConfigurationProperties(prefix = "janus.events.kafka")
public record KafkaEventConsumerProperties(List<String> bootstrapServers, String topic, String consumerGroup,
                                           Duration retryInterval) {

    private static final Duration MIN_RETRY_INTERVAL = Duration.ofMillis(1);

    @SuppressWarnings("java:S2201")
    public KafkaEventConsumerProperties {
        if (bootstrapServers == null || bootstrapServers.isEmpty()
                || bootstrapServers.stream().anyMatch(server -> server == null || server.isBlank())) {
            throw new InvalidConfigurationException("janus.events.kafka.bootstrap-servers must be configured");
        }
        bootstrapServers = List.copyOf(bootstrapServers);
        if (topic == null || topic.isBlank()) {
            throw new InvalidConfigurationException("janus.events.kafka.topic must be configured");
        }
        if (consumerGroup == null || consumerGroup.isBlank()) {
            throw new InvalidConfigurationException("janus.events.kafka.consumer-group must be configured");
        }
        if (retryInterval == null || retryInterval.compareTo(MIN_RETRY_INTERVAL) < 0) {
            throw new InvalidConfigurationException("janus.events.kafka.retry-interval must be at least one millisecond");
        }
        try {
            retryInterval.toMillis();
        } catch (ArithmeticException _) {
            throw new InvalidConfigurationException("janus.events.kafka.retry-interval is too large");
        }
    }
}
