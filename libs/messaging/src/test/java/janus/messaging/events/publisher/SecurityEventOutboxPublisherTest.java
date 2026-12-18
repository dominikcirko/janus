package janus.messaging.events.publisher;

import com.google.protobuf.InvalidProtocolBufferException;
import janus.messaging.events.publisher.exception.EventPublishingException;
import janus.messaging.events.publisher.exception.InvalidSecurityEventException;
import janus.messaging.outbox.OutboxMessage;
import janus.messaging.outbox.exception.InvalidOutboxMessageException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static janus.messaging.events.testdata.SecurityEventTestDataFactory.EVENT_ID;
import static janus.messaging.events.testdata.SecurityEventTestDataFactory.EVENT_MESSAGE_TYPE;
import static janus.messaging.events.testdata.SecurityEventTestDataFactory.OTHER_EVENT_ID;
import static janus.messaging.events.testdata.SecurityEventTestDataFactory.createSecurityEvent;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SecurityEventOutboxPublisherTest {

    private static final String UNSUPPORTED_MESSAGE_TYPE = "example.unsupported.Event";
    private static final String FAILURE_MESSAGE = "Kafka unavailable";
    private static final byte INVALID_PROTOBUF_TAG = 15;
    private static final byte[] MALFORMED_PAYLOAD = {INVALID_PROTOBUF_TAG};
    private static final long WAIT_SECONDS = 5;

    @Mock
    private EventPublisher publisherMock;

    private SecurityEventOutboxPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new SecurityEventOutboxPublisher(publisherMock);
    }

    @Test
    void testWhenStoredEventValid_thenDecodeAndPreservePublicationOutcome() throws Exception {
        var event = createSecurityEvent();
        var message = new OutboxMessage(EVENT_ID, EVENT_MESSAGE_TYPE, event.toByteArray());
        var acknowledgment = new CompletableFuture<Void>();
        when(publisherMock.publish(event)).thenReturn(acknowledgment);

        var result = publisher.publish(message);

        assertFalse(result.isDone());
        verify(publisherMock).publish(event);
        verifyNoMoreInteractions(publisherMock);
        acknowledgment.complete(null);
        result.get(WAIT_SECONDS, TimeUnit.SECONDS);
    }

    @Test
    void testWhenMessageTypeUnsupported_thenRejectBeforePublishing() {
        var event = createSecurityEvent();
        var message = new OutboxMessage(EVENT_ID, UNSUPPORTED_MESSAGE_TYPE, event.toByteArray());

        assertThrows(InvalidOutboxMessageException.class, () -> publisher.publish(message));

        verifyNoInteractions(publisherMock);
    }

    @Test
    void testWhenPayloadMalformed_thenClassifyAsInvalidOutboxMessage() {
        var message = new OutboxMessage(EVENT_ID, EVENT_MESSAGE_TYPE, MALFORMED_PAYLOAD);

        var exception = assertThrows(InvalidOutboxMessageException.class, () -> publisher.publish(message));

        assertInstanceOf(InvalidProtocolBufferException.class, exception.getCause());
        verifyNoInteractions(publisherMock);
    }

    @Test
    void testWhenStoredIdDiffersFromEventId_thenRejectBeforePublishing() {
        var event = createSecurityEvent();
        var message = new OutboxMessage(OTHER_EVENT_ID, EVENT_MESSAGE_TYPE, event.toByteArray());

        assertThrows(InvalidOutboxMessageException.class, () -> publisher.publish(message));

        verifyNoInteractions(publisherMock);
    }

    @Test
    void testWhenDecodedEventInvalid_thenClassifyAsInvalidOutboxMessage() {
        var event = createSecurityEvent().toBuilder().clearTenantId().build();
        var message = new OutboxMessage(EVENT_ID, EVENT_MESSAGE_TYPE, event.toByteArray());

        var exception = assertThrows(InvalidOutboxMessageException.class, () -> publisher.publish(message));

        assertInstanceOf(InvalidSecurityEventException.class, exception.getCause());
        verifyNoInteractions(publisherMock);
    }

    @Test
    void testWhenTransportFailsLater_thenPreserveTransportFailure() {
        var event = createSecurityEvent();
        var message = new OutboxMessage(EVENT_ID, EVENT_MESSAGE_TYPE, event.toByteArray());
        var acknowledgment = new CompletableFuture<Void>();
        var failure = new EventPublishingException(FAILURE_MESSAGE, new IllegalStateException(FAILURE_MESSAGE));
        when(publisherMock.publish(event)).thenReturn(acknowledgment);
        var result = publisher.publish(message);

        acknowledgment.completeExceptionally(failure);

        var completion = assertThrows(ExecutionException.class, () -> result.get(WAIT_SECONDS, TimeUnit.SECONDS));
        assertSame(failure, completion.getCause());
    }

    @Test
    void testWhenTransportThrows_thenKeepFailureRetryable() {
        var event = createSecurityEvent();
        var message = new OutboxMessage(EVENT_ID, EVENT_MESSAGE_TYPE, event.toByteArray());
        var failure = new EventPublishingException(FAILURE_MESSAGE, new IllegalStateException(FAILURE_MESSAGE));
        when(publisherMock.publish(event)).thenThrow(failure);

        var exception = assertThrows(EventPublishingException.class, () -> publisher.publish(message));

        assertSame(failure, exception);
    }
}
