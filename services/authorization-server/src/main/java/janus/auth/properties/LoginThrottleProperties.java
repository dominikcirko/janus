package janus.auth.properties;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "janus.oauth2.login")
public record LoginThrottleProperties(int maxAttempts, Duration attemptWindow) {

    private static final Duration MIN_ATTEMPT_WINDOW = Duration.ofSeconds(1);

    @SuppressWarnings("java:S2201")
    public LoginThrottleProperties {
        if (maxAttempts <= 0) {
            throw new InvalidConfigurationException("janus.oauth2.login.max-attempts must be positive");
        }
        boolean windowTooShort = attemptWindow != null && attemptWindow.compareTo(MIN_ATTEMPT_WINDOW) < 0;
        if (attemptWindow == null || windowTooShort) {
            throw new InvalidConfigurationException("janus.oauth2.login.attempt-window must be at least one second");
        }
        try {
            attemptWindow.toMillis();
        } catch (ArithmeticException _) {
            throw new InvalidConfigurationException("janus.oauth2.login.attempt-window is too large");
        }
    }
}
