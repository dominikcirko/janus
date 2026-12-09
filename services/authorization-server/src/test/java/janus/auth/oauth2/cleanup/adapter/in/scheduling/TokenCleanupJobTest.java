package janus.auth.oauth2.cleanup.adapter.in.scheduling;

import janus.auth.config.testhelper.TokenCleanupTestConfig;
import janus.auth.oauth2.cleanup.application.port.usecase.TokenCleanupUseCase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.TaskScheduler;

import java.time.Duration;
import java.time.Instant;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
public class TokenCleanupJobTest {

    private static final String INTERVAL_PROPERTY = "janus.oauth2.cleanup.interval=";
    private static final String BATCH_SIZE_PROPERTY = "janus.oauth2.cleanup.batch-size=";
    private static final long SHORT_INTERVAL_MILLIS = 250;
    private static final long LONG_INTERVAL_SECONDS = 3;
    private static final int SMALL_BATCH_SIZE = 7;
    private static final int LARGE_BATCH_SIZE = 131;

    @Mock
    private TokenCleanupUseCase cleanupUseCaseMock;
    @Mock
    private TaskScheduler schedulerMock;

    private ApplicationContextRunner contextRunner;

    @BeforeEach
    void setUp() {
        contextRunner = new ApplicationContextRunner()
                .withUserConfiguration(TokenCleanupTestConfig.class)
                .withBean(TokenCleanupJob.class)
                .withBean(TokenCleanupUseCase.class, () -> cleanupUseCaseMock)
                .withBean(TaskScheduler.class, () -> schedulerMock);
    }

    @ParameterizedTest
    @MethodSource("schedulingSettings")
    void testWhenCleanupScheduled_thenUseConfiguredFixedDelayAndCurrentCutoff(
            String intervalSetting, Duration expectedInterval, int batchSize) {
        contextRunner.withPropertyValues(INTERVAL_PROPERTY + intervalSetting, BATCH_SIZE_PROPERTY + batchSize)
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    var taskCaptor = ArgumentCaptor.forClass(Runnable.class);
                    verify(schedulerMock).scheduleWithFixedDelay(
                            taskCaptor.capture(), any(Instant.class), eq(expectedInterval));
                    verifyNoMoreInteractions(schedulerMock);
                    verifyNoInteractions(cleanupUseCaseMock);

                    var beforeCleanup = Instant.now();
                    taskCaptor.getValue().run();
                    var afterCleanup = Instant.now();

                    var cutoffCaptor = ArgumentCaptor.forClass(Instant.class);
                    verify(cleanupUseCaseMock).cleanup(cutoffCaptor.capture(), eq(batchSize));
                    assertFalse(cutoffCaptor.getValue().isBefore(beforeCleanup));
                    assertFalse(cutoffCaptor.getValue().isAfter(afterCleanup));
                    verifyNoMoreInteractions(cleanupUseCaseMock);
                });
    }

    private static Stream<Arguments> schedulingSettings() {
        return Stream.of(
                Arguments.of("250ms", Duration.ofMillis(SHORT_INTERVAL_MILLIS), SMALL_BATCH_SIZE),
                Arguments.of("PT3S", Duration.ofSeconds(LONG_INTERVAL_SECONDS), LARGE_BATCH_SIZE));
    }
}
