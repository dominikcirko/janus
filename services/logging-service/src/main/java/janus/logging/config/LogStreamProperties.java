package janus.logging.config;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "janus.logging.stream")
public record LogStreamProperties(int bufferCapacity) {

    private static final int MIN_BUFFER_CAPACITY = 1;

    public LogStreamProperties {
        if (bufferCapacity < MIN_BUFFER_CAPACITY) {
            throw new InvalidConfigurationException("janus.logging.stream.buffer-capacity must be positive");
        }
    }
}
