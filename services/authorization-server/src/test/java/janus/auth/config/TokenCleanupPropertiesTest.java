package janus.auth.config;

import janus.auth.properties.TokenCleanupProperties;
import janus.auth.config.testhelper.TokenCleanupTestConfig;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.NestedExceptionUtils;

import java.time.Duration;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class TokenCleanupPropertiesTest {

    private static final long MIN_INTERVAL_MILLIS = 1;
    private static final long SUB_MILLISECOND_ADJUSTMENT_NANOS = 1;
    private static final int MIN_BATCH_SIZE = 1;
    private static final int ZERO_BATCH_SIZE = 0;
    private static final int NEGATIVE_BATCH_SIZE = -1;
    private static final int CUSTOM_BATCH_SIZE = 87;
    private static final long CUSTOM_INTERVAL_MILLIS = 125;
    private static final long ISO_INTERVAL_SECONDS = 2;
    private static final Duration MIN_INTERVAL = Duration.ofMillis(MIN_INTERVAL_MILLIS);
    private static final String INTERVAL_PROPERTY = "janus.oauth2.cleanup.interval=";
    private static final String BATCH_SIZE_PROPERTY = "janus.oauth2.cleanup.batch-size=";
    private static final String MIN_INTERVAL_SETTING = "1ms";
    private static final String INTERVAL_REQUIRED_MESSAGE =
            "janus.oauth2.cleanup.interval must be at least one millisecond";
    private static final String INTERVAL_OVERFLOW_MESSAGE = "janus.oauth2.cleanup.interval is too large";
    private static final String BATCH_SIZE_REQUIRED_MESSAGE = "janus.oauth2.cleanup.batch-size must be positive";

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(TokenCleanupTestConfig.class);

    @ParameterizedTest
    @MethodSource("invalidIntervals")
    void testWhenIntervalMissingOrBelowOneMillisecond_thenRejectConfiguration(Duration interval) {
        var exception = assertThrows(InvalidConfigurationException.class,
                () -> new TokenCleanupProperties(interval, MIN_BATCH_SIZE));

        assertEquals(INTERVAL_REQUIRED_MESSAGE, exception.getMessage());
    }

    @Test
    void testWhenIntervalOverflowsMilliseconds_thenRejectConfiguration() {
        var interval = Duration.ofMillis(Long.MAX_VALUE).plusMillis(MIN_INTERVAL_MILLIS);

        var exception = assertThrows(InvalidConfigurationException.class,
                () -> new TokenCleanupProperties(interval, MIN_BATCH_SIZE));

        assertEquals(INTERVAL_OVERFLOW_MESSAGE, exception.getMessage());
    }

    @ParameterizedTest
    @MethodSource("invalidBatchSizes")
    void testWhenBatchSizeNotPositive_thenRejectConfiguration(int batchSize) {
        var exception = assertThrows(InvalidConfigurationException.class,
                () -> new TokenCleanupProperties(MIN_INTERVAL, batchSize));

        assertEquals(BATCH_SIZE_REQUIRED_MESSAGE, exception.getMessage());
    }

    @ParameterizedTest
    @MethodSource("boundarySettings")
    void testWhenSettingsAtSupportedBoundaries_thenRetainConfiguredValues(Duration interval, int batchSize) {
        var properties = new TokenCleanupProperties(interval, batchSize);

        assertEquals(interval, properties.interval());
        assertEquals(batchSize, properties.batchSize());
    }

    @ParameterizedTest
    @MethodSource("bindingSettings")
    void testWhenPropertiesSupplied_thenBindDurationAndBatchSize(
            String intervalSetting, Duration expectedInterval, int batchSize) {
        contextRunner.withPropertyValues(INTERVAL_PROPERTY + intervalSetting, BATCH_SIZE_PROPERTY + batchSize)
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    var properties = context.getBean(TokenCleanupProperties.class);

                    assertEquals(expectedInterval, properties.interval());
                    assertEquals(batchSize, properties.batchSize());
                });
    }

    @ParameterizedTest
    @MethodSource("missingSettings")
    void testWhenRequiredPropertyMissing_thenFailStartup(String remainingSetting, String expectedMessage) {
        contextRunner.withPropertyValues(remainingSetting).run(context -> {
            var failure = context.getStartupFailure();

            assertNotNull(failure);
            var exception = assertInstanceOf(InvalidConfigurationException.class,
                    NestedExceptionUtils.getMostSpecificCause(failure));
            assertEquals(expectedMessage, exception.getMessage());
        });
    }

    private static Stream<Duration> invalidIntervals() {
        return Stream.of(null, Duration.ZERO, MIN_INTERVAL.negated(),
                MIN_INTERVAL.minusNanos(SUB_MILLISECOND_ADJUSTMENT_NANOS));
    }

    private static Stream<Integer> invalidBatchSizes() {
        return Stream.of(ZERO_BATCH_SIZE, NEGATIVE_BATCH_SIZE);
    }

    private static Stream<Arguments> boundarySettings() {
        return Stream.of(
                Arguments.of(MIN_INTERVAL, MIN_BATCH_SIZE),
                Arguments.of(Duration.ofMillis(Long.MAX_VALUE), Integer.MAX_VALUE));
    }

    private static Stream<Arguments> bindingSettings() {
        return Stream.of(
                Arguments.of("125ms", Duration.ofMillis(CUSTOM_INTERVAL_MILLIS), CUSTOM_BATCH_SIZE),
                Arguments.of("PT2S", Duration.ofSeconds(ISO_INTERVAL_SECONDS), MIN_BATCH_SIZE));
    }

    private static Stream<Arguments> missingSettings() {
        return Stream.of(
                Arguments.of(BATCH_SIZE_PROPERTY + MIN_BATCH_SIZE, INTERVAL_REQUIRED_MESSAGE),
                Arguments.of(INTERVAL_PROPERTY + MIN_INTERVAL_SETTING, BATCH_SIZE_REQUIRED_MESSAGE));
    }
}
