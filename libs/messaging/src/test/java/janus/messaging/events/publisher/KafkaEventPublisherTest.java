package janus.messaging.events.publisher;

import janus.events.v1.SecurityEvent;
import janus.messaging.events.publisher.exception.EventPublishingException;
import janus.messaging.events.publisher.exception.InvalidSecurityEventException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.support.SendResult;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static janus.messaging.events.testdata.SecurityEventTestDataFactory.ORGANIZATION_ID;
import static janus.messaging.events.testdata.SecurityEventTestDataFactory.TENANT_ID;
import static janus.messaging.events.testdata.SecurityEventTestDataFactory.createSecurityEvent;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KafkaEventPublisherTest {

    private static final String TOPIC = "janus.events";
    private static final String TENANT_KEY = "tenant:" + TENANT_ID;
    private static final String FAILURE_MESSAGE = "Kafka unavailable";
    private static final long WAIT_SECONDS = 5;

    @Mock
    private KafkaOperations<String, SecurityEvent> kafkaMock;

    private KafkaEventPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new KafkaEventPublisher(kafkaMock, TOPIC);
    }

    @Test
    void testWhenKafkaAcknowledges_thenCompletePublicationSuccessfully() throws Exception {
        var event = createSecurityEvent();
        var acknowledgment = new CompletableFuture<SendResult<String, SecurityEvent>>();
        when(kafkaMock.send(TOPIC, TENANT_KEY, event)).thenReturn(acknowledgment);

        var result = publisher.publish(event);

        assertFalse(result.isDone());
        acknowledgment.complete(null);
        assertNull(result.get(WAIT_SECONDS, TimeUnit.SECONDS));
        verify(kafkaMock).send(TOPIC, TENANT_KEY, event);
        verifyNoMoreInteractions(kafkaMock);
    }

    @Test
    void testWhenTenantAndOrganizationPresent_thenRouteByTenant() throws Exception {
        var event = createSecurityEvent().toBuilder().setOrganizationId(ORGANIZATION_ID).build();
        when(kafkaMock.send(TOPIC, TENANT_KEY, event))
                .thenReturn(CompletableFuture.completedFuture(null));

        publisher.publish(event).get(WAIT_SECONDS, TimeUnit.SECONDS);

        verify(kafkaMock).send(TOPIC, TENANT_KEY, event);
        verifyNoMoreInteractions(kafkaMock);
    }

    @Test
    void testWhenSendThrows_thenReturnFailedPublicationWithOriginalCause() {
        var event = createSecurityEvent();
        var failure = new IllegalStateException(FAILURE_MESSAGE);
        when(kafkaMock.send(TOPIC, TENANT_KEY, event)).thenThrow(failure);

        var result = publisher.publish(event);

        var completion = assertThrows(ExecutionException.class, () -> result.get(WAIT_SECONDS, TimeUnit.SECONDS));
        var exception = assertInstanceOf(EventPublishingException.class, completion.getCause());
        assertSame(failure, exception.getCause());
    }

    @Test
    void testWhenAcknowledgmentFails_thenFailPublicationWithOriginalCause() {
        var event = createSecurityEvent();
        var acknowledgment = new CompletableFuture<SendResult<String, SecurityEvent>>();
        var failure = new IllegalStateException(FAILURE_MESSAGE);
        when(kafkaMock.send(TOPIC, TENANT_KEY, event)).thenReturn(acknowledgment);
        var result = publisher.publish(event);

        acknowledgment.completeExceptionally(failure);

        var completion = assertThrows(ExecutionException.class, () -> result.get(WAIT_SECONDS, TimeUnit.SECONDS));
        var exception = assertInstanceOf(EventPublishingException.class, completion.getCause());
        assertSame(failure, exception.getCause());
    }

    @Test
    void testWhenEventInvalid_thenRejectBeforeSending() {
        var event = createSecurityEvent().toBuilder().clearTenantId().build();

        assertThrows(InvalidSecurityEventException.class, () -> publisher.publish(event));

        verifyNoInteractions(kafkaMock);
    }
}
