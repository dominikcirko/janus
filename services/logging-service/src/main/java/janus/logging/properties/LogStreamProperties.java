package janus.logging.properties;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "janus.logging.stream")
public record LogStreamProperties(int bufferCapacity, Duration heartbeatInterval) {

    private static final int MIN_BUFFER_CAPACITY = 1;
    private static final Duration MIN_HEARTBEAT_INTERVAL = Duration.ofSeconds(1);

    @SuppressWarnings("java:S2201")
    public LogStreamProperties {
        if (bufferCapacity < MIN_BUFFER_CAPACITY) {
            throw new InvalidConfigurationException("janus.logging.stream.buffer-capacity must be positive");
        }
        if (heartbeatInterval == null || heartbeatInterval.compareTo(MIN_HEARTBEAT_INTERVAL) < 0) {
            throw new InvalidConfigurationException("janus.logging.stream.heartbeat-interval must be at least one second");
        }
        try {
            heartbeatInterval.toNanos();
        } catch (ArithmeticException _) {
            throw new InvalidConfigurationException("janus.logging.stream.heartbeat-interval is too large");
        }
    }
}
