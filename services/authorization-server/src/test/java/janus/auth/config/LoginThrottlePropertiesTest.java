package janus.auth.config;

import janus.auth.properties.LoginThrottleProperties;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Duration;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class LoginThrottlePropertiesTest {

    private static final String MAX_ATTEMPTS_REQUIRED = "janus.oauth2.login.max-attempts must be positive";
    private static final String WINDOW_REQUIRED = "janus.oauth2.login.attempt-window must be at least one second";
    private static final String WINDOW_TOO_LARGE = "janus.oauth2.login.attempt-window is too large";
    private static final int VALID_MAX_ATTEMPTS = 7;
    private static final int MIN_MAX_ATTEMPTS = 1;
    private static final int ZERO_MAX_ATTEMPTS = 0;
    private static final int NEGATIVE_MAX_ATTEMPTS = -1;
    private static final long MIN_WINDOW_SECONDS = 1L;
    private static final long NEGATIVE_WINDOW_SECONDS = -1L;
    private static final long BELOW_MIN_WINDOW_MILLIS = 999L;
    private static final long ONE_NANOSECOND = 1L;
    private static final long ONE_MILLISECOND = 1L;
    private static final long VALID_WINDOW_MILLIS = 12_345L;
    private static final Duration MIN_WINDOW = Duration.ofSeconds(MIN_WINDOW_SECONDS);
    private static final Duration MAX_WINDOW = Duration.ofMillis(Long.MAX_VALUE);

    @ParameterizedTest
    @MethodSource("invalidMaxAttempts")
    void testWhenMaxAttemptsNotPositive_thenRejectConfiguration(int maxAttempts) {
        var failure = assertThrows(InvalidConfigurationException.class,
                () -> new LoginThrottleProperties(maxAttempts, MIN_WINDOW));

        assertEquals(MAX_ATTEMPTS_REQUIRED, failure.getMessage());
    }

    @ParameterizedTest
    @MethodSource("invalidWindows")
    void testWhenWindowMissingOrBelowMinimum_thenRejectConfiguration(Duration window) {
        var failure = assertThrows(InvalidConfigurationException.class,
                () -> new LoginThrottleProperties(VALID_MAX_ATTEMPTS, window));

        assertEquals(WINDOW_REQUIRED, failure.getMessage());
    }

    @ParameterizedTest
    @MethodSource("validMaxAttempts")
    void testWhenMaxAttemptsPositiveAndWindowExactlyMinimum_thenRetainConfiguration(int maxAttempts) {
        var properties = assertDoesNotThrow(() -> new LoginThrottleProperties(maxAttempts, MIN_WINDOW));

        assertEquals(maxAttempts, properties.maxAttempts());
        assertEquals(MIN_WINDOW, properties.attemptWindow());
    }

    @ParameterizedTest
    @MethodSource("validWindows")
    void testWhenWindowAtLeastMinimumAndMillisRepresentable_thenRetainConfiguration(Duration window) {
        var properties = assertDoesNotThrow(() -> new LoginThrottleProperties(VALID_MAX_ATTEMPTS, window));

        assertEquals(VALID_MAX_ATTEMPTS, properties.maxAttempts());
        assertEquals(window, properties.attemptWindow());
    }

    @ParameterizedTest
    @MethodSource("overflowingWindows")
    void testWhenWindowMillisOverflow_thenRejectConfiguration(Duration window) {
        var failure = assertThrows(InvalidConfigurationException.class,
                () -> new LoginThrottleProperties(VALID_MAX_ATTEMPTS, window));

        assertEquals(WINDOW_TOO_LARGE, failure.getMessage());
    }

    private static Stream<Integer> invalidMaxAttempts() {
        return Stream.of(ZERO_MAX_ATTEMPTS, NEGATIVE_MAX_ATTEMPTS, Integer.MIN_VALUE);
    }

    private static Stream<Duration> invalidWindows() {
        return Stream.of(null, Duration.ofSeconds(NEGATIVE_WINDOW_SECONDS), Duration.ZERO,
                Duration.ofMillis(BELOW_MIN_WINDOW_MILLIS), MIN_WINDOW.minusNanos(ONE_NANOSECOND));
    }

    private static Stream<Integer> validMaxAttempts() {
        return Stream.of(MIN_MAX_ATTEMPTS, VALID_MAX_ATTEMPTS, Integer.MAX_VALUE);
    }

    private static Stream<Duration> validWindows() {
        return Stream.of(MIN_WINDOW, Duration.ofMillis(VALID_WINDOW_MILLIS), MAX_WINDOW);
    }

    private static Stream<Duration> overflowingWindows() {
        return Stream.of(MAX_WINDOW.plusMillis(ONE_MILLISECOND), Duration.ofSeconds(Long.MAX_VALUE));
    }
}
