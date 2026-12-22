package janus.auth.properties;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "janus.oauth2.cleanup")
public record TokenCleanupProperties(Duration interval, int batchSize) {

    private static final Duration MIN_CLEANUP_INTERVAL = Duration.ofMillis(1);

    @SuppressWarnings("java:S2201")
    public TokenCleanupProperties {
        boolean intervalTooShort = interval != null && interval.compareTo(MIN_CLEANUP_INTERVAL) < 0;
        if (interval == null || intervalTooShort) {
            throw new InvalidConfigurationException("janus.oauth2.cleanup.interval must be at least one millisecond");
        }
        try {
            interval.toMillis();
        } catch (ArithmeticException _) {
            throw new InvalidConfigurationException("janus.oauth2.cleanup.interval is too large");
        }
        if (batchSize <= 0) {
            throw new InvalidConfigurationException("janus.oauth2.cleanup.batch-size must be positive");
        }
    }
}
