package janus.messaging.outbox;

import janus.messaging.config.outbox.OutboxProperties;
import janus.messaging.outbox.exception.InvalidOutboxMessageException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboxRelayTest {

    private static final String MESSAGE_ID = "outbox-message";
    private static final String OTHER_MESSAGE_ID = "another-outbox-message";
    private static final String MESSAGE_TYPE = "example.event";
    private static final String FAILURE_MESSAGE = "Transport unavailable";
    private static final byte[] PAYLOAD = MESSAGE_ID.getBytes(StandardCharsets.UTF_8);
    private static final UUID CLAIM_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final int BATCH_SIZE = 2;
    private static final int UPDATED_ROW = 1;
    private static final int ONE_SIGNAL = 1;
    private static final long NO_FAILURES = 0;
    private static final long ONE_FAILURE = 1;
    private static final long WAIT_SECONDS = 5;
    private static final double RETRY_MULTIPLIER = 2;
    private static final Duration POLL_INTERVAL = Duration.ofSeconds(1);
    private static final Duration CLAIM_DURATION = Duration.ofMinutes(5);
    private static final Duration PUBLISH_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration TIMEOUT_TEST_DURATION = Duration.ofMillis(1);
    private static final Duration INITIAL_RETRY_DELAY = Duration.ofSeconds(1);
    private static final Duration FIRST_RETRY_MINIMUM = Duration.ofMillis(500);
    private static final Duration SECOND_RETRY_MINIMUM = Duration.ofSeconds(1);
    private static final Duration SECOND_RETRY_MAXIMUM = Duration.ofSeconds(2);
    private static final Duration CAPPED_RETRY_MINIMUM = Duration.ofSeconds(30);
    private static final Duration MAX_RETRY_DELAY = Duration.ofMinutes(1);
    private static final OutboxMessage MESSAGE = new OutboxMessage(MESSAGE_ID, MESSAGE_TYPE, PAYLOAD);
    private static final OutboxClaim CLAIM = new OutboxClaim(MESSAGE, CLAIM_ID, NO_FAILURES);
    private static final List<Arguments> RETRY_ATTEMPTS = List.of(
            Arguments.of(NO_FAILURES, FIRST_RETRY_MINIMUM, INITIAL_RETRY_DELAY),
            Arguments.of(ONE_FAILURE, SECOND_RETRY_MINIMUM, SECOND_RETRY_MAXIMUM),
            Arguments.of(Long.MAX_VALUE, CAPPED_RETRY_MINIMUM, MAX_RETRY_DELAY));

    @Mock
    private OutboxRepository repositoryMock;
    @Mock
    private OutboxMessagePublisher publisherMock;

    private OutboxRelay relay;

    @BeforeEach
    void setUp() {
        var properties = new OutboxProperties(POLL_INTERVAL, BATCH_SIZE, CLAIM_DURATION, PUBLISH_TIMEOUT,
                INITIAL_RETRY_DELAY, MAX_RETRY_DELAY, RETRY_MULTIPLIER);
        relay = new OutboxRelay(repositoryMock, publisherMock, properties);
    }

    @Test
    void testWhenNoMessageReady_thenStopWithoutPublishing() {
        when(repositoryMock.claim(CLAIM_DURATION)).thenReturn(Optional.empty());

        relay.publishPending();

        verify(repositoryMock).claim(CLAIM_DURATION);
        verifyNoMoreInteractions(repositoryMock);
        verifyNoInteractions(publisherMock);
    }

    @Test
    void testWhenAcknowledged_thenDeleteBeforeClaimingNextMessage() {
        when(repositoryMock.claim(CLAIM_DURATION)).thenReturn(Optional.of(CLAIM), Optional.empty());
        when(publisherMock.publish(MESSAGE)).thenReturn(CompletableFuture.completedFuture(null));
        when(repositoryMock.deletePublished(CLAIM)).thenReturn(UPDATED_ROW);

        relay.publishPending();

        var order = inOrder(repositoryMock, publisherMock);
        order.verify(repositoryMock).claim(CLAIM_DURATION);
        order.verify(publisherMock).publish(MESSAGE);
        order.verify(repositoryMock).deletePublished(CLAIM);
        order.verify(repositoryMock).claim(CLAIM_DURATION);
        verifyNoMoreInteractions(repositoryMock, publisherMock);
    }

    @Test
    void testWhenAcknowledgmentPending_thenRetainMessageUntilItCompletes() throws Exception {
        var acknowledgment = new CompletableFuture<Void>();
        var publishing = new CountDownLatch(ONE_SIGNAL);
        when(repositoryMock.claim(CLAIM_DURATION)).thenReturn(Optional.of(CLAIM), Optional.empty());
        when(publisherMock.publish(MESSAGE)).thenAnswer(_ -> {
            publishing.countDown();
            return acknowledgment;
        });
        when(repositoryMock.deletePublished(CLAIM)).thenAnswer(_ -> {
            assertTrue(acknowledgment.isDone());
            assertFalse(acknowledgment.isCompletedExceptionally());
            return UPDATED_ROW;
        });

        try (var executor = Executors.newSingleThreadExecutor()) {
            var execution = executor.submit(relay::publishPending);
            try {
                assertTrue(publishing.await(WAIT_SECONDS, TimeUnit.SECONDS));
                assertFalse(execution.isDone());
                verify(repositoryMock, never()).deletePublished(CLAIM);
            } finally {
                acknowledgment.complete(null);
            }
            execution.get(WAIT_SECONDS, TimeUnit.SECONDS);
        }

        verify(repositoryMock).deletePublished(CLAIM);
        verify(repositoryMock, never()).recordFailure(any(), any(), any(), anyBoolean());
    }

    @Test
    void testWhenFirstMessageFails_thenPublishNextWithinBatchLimit() {
        var secondMessage = new OutboxMessage(OTHER_MESSAGE_ID, MESSAGE_TYPE, PAYLOAD);
        var secondClaim = new OutboxClaim(secondMessage, CLAIM_ID, NO_FAILURES);
        var failure = new IllegalStateException(FAILURE_MESSAGE);
        when(repositoryMock.claim(CLAIM_DURATION)).thenReturn(Optional.of(CLAIM), Optional.of(secondClaim));
        when(publisherMock.publish(MESSAGE)).thenReturn(CompletableFuture.failedFuture(failure));
        when(repositoryMock.recordFailure(eq(CLAIM), any(), eq(failure), eq(false))).thenReturn(UPDATED_ROW);
        when(publisherMock.publish(secondMessage)).thenReturn(CompletableFuture.completedFuture(null));
        when(repositoryMock.deletePublished(secondClaim)).thenReturn(UPDATED_ROW);

        relay.publishPending();

        var order = inOrder(repositoryMock, publisherMock);
        order.verify(repositoryMock).claim(CLAIM_DURATION);
        order.verify(publisherMock).publish(MESSAGE);
        order.verify(repositoryMock).recordFailure(eq(CLAIM), any(), eq(failure), eq(false));
        order.verify(repositoryMock).claim(CLAIM_DURATION);
        order.verify(publisherMock).publish(secondMessage);
        order.verify(repositoryMock).deletePublished(secondClaim);
        verifyNoMoreInteractions(repositoryMock, publisherMock);
    }

    @ParameterizedTest
    @FieldSource("RETRY_ATTEMPTS")
    void testWhenPublicationFails_thenScheduleBoundedRetry(long failures, Duration minimum, Duration maximum) {
        var claim = new OutboxClaim(MESSAGE, CLAIM_ID, failures);
        var failure = new IllegalStateException(FAILURE_MESSAGE);
        when(repositoryMock.claim(CLAIM_DURATION)).thenReturn(Optional.of(claim), Optional.empty());
        when(publisherMock.publish(MESSAGE)).thenReturn(CompletableFuture.failedFuture(failure));
        when(repositoryMock.recordFailure(eq(claim), any(), eq(failure), eq(false))).thenReturn(UPDATED_ROW);

        relay.publishPending();

        var delay = ArgumentCaptor.forClass(Duration.class);
        verify(repositoryMock).recordFailure(eq(claim), delay.capture(), eq(failure), eq(false));
        var retryMillis = delay.getValue().toMillis();
        assertTrue(retryMillis >= minimum.toMillis());
        assertTrue(retryMillis < maximum.toMillis());
        verify(repositoryMock, never()).deletePublished(any());
    }

    @Test
    void testWhenPublisherThrows_thenScheduleRetryWithoutDeletingMessage() {
        var failure = new IllegalStateException(FAILURE_MESSAGE);
        when(repositoryMock.claim(CLAIM_DURATION)).thenReturn(Optional.of(CLAIM), Optional.empty());
        when(publisherMock.publish(MESSAGE)).thenThrow(failure);
        when(repositoryMock.recordFailure(eq(CLAIM), any(), eq(failure), eq(false))).thenReturn(UPDATED_ROW);

        relay.publishPending();

        verify(repositoryMock).recordFailure(eq(CLAIM), any(), eq(failure), eq(false));
        verify(repositoryMock, never()).deletePublished(any());
    }

    @Test
    void testWhenInvalidPayloadWrappedInFutureFailure_thenBlockItWithoutRetryDelay() {
        var failure = new InvalidOutboxMessageException(FAILURE_MESSAGE);
        when(repositoryMock.claim(CLAIM_DURATION)).thenReturn(Optional.of(CLAIM), Optional.empty());
        when(publisherMock.publish(MESSAGE))
                .thenReturn(CompletableFuture.failedFuture(new CompletionException(failure)));
        when(repositoryMock.recordFailure(CLAIM, Duration.ZERO, failure, true)).thenReturn(UPDATED_ROW);

        relay.publishPending();

        verify(repositoryMock).recordFailure(CLAIM, Duration.ZERO, failure, true);
        verify(repositoryMock, never()).deletePublished(any());
    }

    @Test
    void testWhenPublicationTimesOut_thenRetainMessageAndScheduleRetry() {
        var properties = new OutboxProperties(POLL_INTERVAL, BATCH_SIZE, CLAIM_DURATION, TIMEOUT_TEST_DURATION,
                INITIAL_RETRY_DELAY, MAX_RETRY_DELAY, RETRY_MULTIPLIER);
        relay = new OutboxRelay(repositoryMock, publisherMock, properties);
        when(repositoryMock.claim(CLAIM_DURATION)).thenReturn(Optional.of(CLAIM), Optional.empty());
        when(publisherMock.publish(MESSAGE)).thenReturn(new CompletableFuture<>());
        when(repositoryMock.recordFailure(eq(CLAIM), any(), any(), eq(false))).thenReturn(UPDATED_ROW);

        relay.publishPending();

        var failure = ArgumentCaptor.forClass(Throwable.class);
        verify(repositoryMock).recordFailure(eq(CLAIM), any(), failure.capture(), eq(false));
        assertInstanceOf(TimeoutException.class, failure.getValue());
        verify(repositoryMock, never()).deletePublished(any());
    }

    @Test
    void testWhenInterrupted_thenPreserveInterruptAndLeaveClaimForRecovery() {
        when(repositoryMock.claim(CLAIM_DURATION)).thenAnswer(_ -> {
            Thread.currentThread().interrupt();
            return Optional.of(CLAIM);
        });
        when(publisherMock.publish(MESSAGE)).thenReturn(new CompletableFuture<>());

        try {
            relay.publishPending();

            assertTrue(Thread.currentThread().isInterrupted());
            verify(repositoryMock).claim(CLAIM_DURATION);
            verify(publisherMock).publish(MESSAGE);
            verifyNoMoreInteractions(repositoryMock, publisherMock);
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void testWhenClaimFails_thenStopPollWithoutPublishing() {
        when(repositoryMock.claim(CLAIM_DURATION)).thenThrow(new IllegalStateException(FAILURE_MESSAGE));

        assertDoesNotThrow(relay::publishPending);

        verify(repositoryMock).claim(CLAIM_DURATION);
        verifyNoMoreInteractions(repositoryMock);
        verifyNoInteractions(publisherMock);
    }
}
