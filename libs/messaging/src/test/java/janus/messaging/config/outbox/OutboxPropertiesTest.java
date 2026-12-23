package janus.messaging.config.outbox;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import janus.messaging.properties.OutboxProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutboxPropertiesTest {

    private static final int BATCH_SIZE = 100;
    private static final int EMPTY_BATCH = 0;
    private static final int NEGATIVE_BATCH = -1;
    private static final long ONE_NANOSECOND = 1;
    private static final double RETRY_MULTIPLIER = 2;
    private static final double NON_GROWING_MULTIPLIER = 1;
    private static final Duration POLL_INTERVAL = Duration.ofSeconds(1);
    private static final Duration CLAIM_DURATION = Duration.ofMinutes(5);
    private static final Duration PUBLISH_TIMEOUT = Duration.ofMinutes(2);
    private static final Duration INITIAL_RETRY_DELAY = Duration.ofSeconds(1);
    private static final Duration MAX_RETRY_DELAY = Duration.ofMinutes(1);
    private static final Duration MIN_DURATION = Duration.ofMillis(1);
    private static final Duration MIN_CLAIM_DURATION = Duration.ofMillis(2);
    private static final List<Integer> INVALID_BATCH_SIZES = List.of(EMPTY_BATCH, NEGATIVE_BATCH);
    private static final List<Double> INVALID_MULTIPLIERS = List.of(
            Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, NON_GROWING_MULTIPLIER);
    private static final List<Duration> INVALID_DURATIONS = Arrays.asList(
            null, Duration.ZERO, MIN_DURATION.minusNanos(ONE_NANOSECOND), Duration.ofSeconds(Long.MAX_VALUE));

    @ParameterizedTest
    @MethodSource("invalidDurations")
    void testWhenDurationInvalid_thenRejectRelevantSetting(String setting, Executable construction) {
        var exception = assertThrows(InvalidConfigurationException.class, construction);

        assertTrue(exception.getMessage().contains(setting));
    }

    @ParameterizedTest
    @FieldSource("INVALID_BATCH_SIZES")
    void testWhenBatchSizeNotPositive_thenRejectConfiguration(int batchSize) {
        assertThrows(InvalidConfigurationException.class, () -> new OutboxProperties(
                POLL_INTERVAL, batchSize, CLAIM_DURATION, PUBLISH_TIMEOUT,
                INITIAL_RETRY_DELAY, MAX_RETRY_DELAY, RETRY_MULTIPLIER));
    }

    @ParameterizedTest
    @FieldSource("INVALID_MULTIPLIERS")
    void testWhenRetriesCannotGrowToFiniteDelays_thenRejectConfiguration(double multiplier) {
        assertThrows(InvalidConfigurationException.class, () -> new OutboxProperties(
                POLL_INTERVAL, BATCH_SIZE, CLAIM_DURATION, PUBLISH_TIMEOUT,
                INITIAL_RETRY_DELAY, MAX_RETRY_DELAY, multiplier));
    }

    @Test
    void testWhenClaimExpiresAtPublishTimeout_thenRejectConfiguration() {
        assertThrows(InvalidConfigurationException.class, () -> new OutboxProperties(
                POLL_INTERVAL, BATCH_SIZE, PUBLISH_TIMEOUT, PUBLISH_TIMEOUT,
                INITIAL_RETRY_DELAY, MAX_RETRY_DELAY, RETRY_MULTIPLIER));
    }

    @Test
    void testWhenClaimExpiresBeforePublishTimeout_thenRejectConfiguration() {
        assertThrows(InvalidConfigurationException.class, () -> new OutboxProperties(
                POLL_INTERVAL, BATCH_SIZE, INITIAL_RETRY_DELAY, PUBLISH_TIMEOUT,
                INITIAL_RETRY_DELAY, MAX_RETRY_DELAY, RETRY_MULTIPLIER));
    }

    @Test
    void testWhenMaximumRetryBelowInitialDelay_thenRejectConfiguration() {
        assertThrows(InvalidConfigurationException.class, () -> new OutboxProperties(
                POLL_INTERVAL, BATCH_SIZE, CLAIM_DURATION, PUBLISH_TIMEOUT,
                MAX_RETRY_DELAY, INITIAL_RETRY_DELAY, RETRY_MULTIPLIER));
    }

    @Test
    void testWhenDurationsAtMinimumAndRetryDelaysEqual_thenAcceptConfiguration() {
        assertDoesNotThrow(() -> new OutboxProperties(MIN_DURATION, BATCH_SIZE, MIN_CLAIM_DURATION,
                MIN_DURATION, MIN_DURATION, MIN_DURATION, RETRY_MULTIPLIER));
    }

    private static Stream<Arguments> invalidDurations() {
        return INVALID_DURATIONS.stream().flatMap(duration -> Stream.of(
                invalid("poll-interval", () -> new OutboxProperties(duration, BATCH_SIZE,
                        CLAIM_DURATION, PUBLISH_TIMEOUT, INITIAL_RETRY_DELAY, MAX_RETRY_DELAY, RETRY_MULTIPLIER)),
                invalid("claim-duration", () -> new OutboxProperties(POLL_INTERVAL, BATCH_SIZE,
                        duration, PUBLISH_TIMEOUT, INITIAL_RETRY_DELAY, MAX_RETRY_DELAY, RETRY_MULTIPLIER)),
                invalid("publish-timeout", () -> new OutboxProperties(POLL_INTERVAL, BATCH_SIZE,
                        CLAIM_DURATION, duration, INITIAL_RETRY_DELAY, MAX_RETRY_DELAY, RETRY_MULTIPLIER)),
                invalid("initial-retry-delay", () -> new OutboxProperties(POLL_INTERVAL, BATCH_SIZE,
                        CLAIM_DURATION, PUBLISH_TIMEOUT, duration, MAX_RETRY_DELAY, RETRY_MULTIPLIER)),
                invalid("max-retry-delay", () -> new OutboxProperties(POLL_INTERVAL, BATCH_SIZE,
                        CLAIM_DURATION, PUBLISH_TIMEOUT, INITIAL_RETRY_DELAY, duration, RETRY_MULTIPLIER))));
    }

    private static Arguments invalid(String setting, Executable construction) {
        return Arguments.of(setting, construction);
    }
}
