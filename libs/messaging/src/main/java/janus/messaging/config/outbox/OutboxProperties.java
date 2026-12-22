package janus.messaging.config.outbox;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "janus.outbox")
@SuppressWarnings("java:S2201")
public record OutboxProperties(Duration pollInterval, int batchSize, Duration claimDuration, Duration publishTimeout,
                               Duration initialRetryDelay, Duration maxRetryDelay, double retryMultiplier) {

    private static final Duration MIN_DURATION = Duration.ofMillis(1);
    private static final double MIN_RETRY_MULTIPLIER = 1.0;

    public OutboxProperties {
        validateDuration(pollInterval, "poll-interval");
        validateDuration(claimDuration, "claim-duration");
        validateDuration(publishTimeout, "publish-timeout");
        validateDuration(initialRetryDelay, "initial-retry-delay");
        validateDuration(maxRetryDelay, "max-retry-delay");
        if (batchSize <= 0) {
            throw new InvalidConfigurationException("janus.outbox.batch-size must be positive");
        }
        if (claimDuration.compareTo(publishTimeout) <= 0) {
            throw new InvalidConfigurationException("janus.outbox.claim-duration must exceed publish-timeout");
        }
        if (maxRetryDelay.compareTo(initialRetryDelay) < 0) {
            throw new InvalidConfigurationException("janus.outbox.max-retry-delay must be at least initial-retry-delay");
        }
        if (!Double.isFinite(retryMultiplier) || retryMultiplier <= MIN_RETRY_MULTIPLIER) {
            throw new InvalidConfigurationException("janus.outbox.retry-multiplier must be finite and greater than one");
        }
    }

    private static void validateDuration(Duration duration, String property) {
        if (duration == null || duration.compareTo(MIN_DURATION) < 0) {
            throw new InvalidConfigurationException("janus.outbox." + property + " must be at least one millisecond");
        }
        try {
            duration.toMillis();
        } catch (ArithmeticException _) {
            throw new InvalidConfigurationException("janus.outbox." + property + " is too large");
        }
    }
}
