package janus.logging.log.adapter.in.kafka;

import janus.events.v1.SecurityEvent;
import janus.logging.log.adapter.in.kafka.mapper.SecurityEventMapper;
import janus.logging.log.application.port.usecase.LogEntryUseCase;
import janus.logging.log.application.port.usecase.model.LogEntry;
import janus.messaging.events.publisher.exception.InvalidSecurityEventException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import java.util.stream.Stream;

import static janus.logging.log.testdata.LogEntryTestDataFactory.OCCURRED_AT;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_TENANT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createSecurityEvent;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
public class SecurityEventListenerTest {

    private static final String STORAGE_FAILURE = "Log storage unavailable";

    @Mock
    private LogEntryUseCase logEntriesMock;

    private SecurityEventListener listener;

    @BeforeEach
    void setUp() {
        listener = new SecurityEventListener(logEntriesMock, Mappers.getMapper(SecurityEventMapper.class));
    }

    @Test
    void testWhenValidEventArrives_thenStoreItsMetadataAndCompleteProtobufPayload() {
        var event = createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID);

        listener.consume(event);

        var entry = ArgumentCaptor.forClass(LogEntry.class);
        verify(logEntriesMock).storeAndBroadcast(entry.capture());
        assertEquals(TEST_EVENT_ID, entry.getValue().eventId());
        assertEquals(TEST_TENANT_ID.toString(), entry.getValue().tenantId());
        assertEquals(OCCURRED_AT, entry.getValue().occurredAt());
        assertEquals(event.getEventType().name(), entry.getValue().eventType());
        assertArrayEquals(event.toByteArray(), entry.getValue().payload());
    }

    @ParameterizedTest
    @MethodSource("invalidEvents")
    void testWhenEventInvalid_thenRejectBeforeStoringAnything(SecurityEvent event) {
        assertThrows(InvalidSecurityEventException.class, () -> listener.consume(event));

        verifyNoInteractions(logEntriesMock);
    }

    @Test
    void testWhenStorageFails_thenPropagateFailureSoKafkaCanRetry() {
        var event = createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID);
        var failure = new DataAccessResourceFailureException(STORAGE_FAILURE);
        doThrow(failure).when(logEntriesMock).storeAndBroadcast(any());

        assertSame(failure, assertThrows(DataAccessResourceFailureException.class, () -> listener.consume(event)));
    }

    private static Stream<SecurityEvent> invalidEvents() {
        var event = createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID);
        return Stream.of(null,
                event.toBuilder().clearTenantId().build(),
                event.toBuilder().clearLoginFailed().build(),
                event.toBuilder().clearEventType().build());
    }
}
