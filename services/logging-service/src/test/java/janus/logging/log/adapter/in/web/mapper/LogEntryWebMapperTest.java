package janus.logging.log.adapter.in.web.mapper;

import com.google.protobuf.InvalidProtocolBufferException;
import janus.events.v1.ActorType;
import janus.events.v1.EventType;
import janus.logging.log.adapter.in.web.dto.details.LoginFailedDetails;
import janus.logging.log.adapter.in.web.exception.LogEntryReadException;
import janus.logging.log.application.port.usecase.model.LogEntry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.util.List;

import static janus.logging.log.testdata.LogEntryTestDataFactory.OCCURRED_AT;
import static janus.logging.log.testdata.LogEntryTestDataFactory.OTHER_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_CLIENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_CORRELATION_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_EVENT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_IP_ADDRESS;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_MESSAGE;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_SOURCE_SERVICE;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_TENANT_ID;
import static janus.logging.log.testdata.LogEntryTestDataFactory.TEST_USER_AGENT;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createLogEntry;
import static janus.logging.log.testdata.LogEntryTestDataFactory.createSecurityEvent;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class LogEntryWebMapperTest {

    private static final byte[] INVALID_PROTOBUF = {(byte) 0xFF};

    private LogEntryWebMapper mapper;

    @BeforeEach
    void setUp() {
        mapper = Mappers.getMapper(LogEntryWebMapper.class);
    }

    @Test
    void testWhenStoredEventValid_thenPreserveMetadataAndReturnTypedDetails() {
        var event = createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID);

        var result = mapper.toResponse(createLogEntry(event));

        var details = assertInstanceOf(LoginFailedDetails.class, result.details());
        assertAll(
                () -> assertEquals(TEST_EVENT_ID, result.eventId()),
                () -> assertEquals(OCCURRED_AT, result.occurredAt()),
                () -> assertEquals(EventType.EVENT_TYPE_LOGIN_FAILED.name(), result.eventType()),
                () -> assertEquals(TEST_SOURCE_SERVICE, result.sourceService()),
                () -> assertEquals(TEST_TENANT_ID.toString(), result.tenantId()),
                () -> assertEquals(ActorType.ACTOR_TYPE_ANONYMOUS.name(), result.actorType()),
                () -> assertEquals(TEST_CLIENT_ID, result.clientId()),
                () -> assertEquals(TEST_CORRELATION_ID, result.correlationId()),
                () -> assertEquals(TEST_IP_ADDRESS, result.ipAddress()),
                () -> assertEquals(TEST_USER_AGENT, result.userAgent()),
                () -> assertEquals(TEST_MESSAGE, result.message()),
                () -> assertEquals(event.getLoginFailed().getReason().name(), details.reason()),
                () -> assertNull(result.organizationId()),
                () -> assertNull(result.actorId()),
                () -> assertNull(result.targetType()),
                () -> assertNull(result.targetId()));
    }

    @Test
    void testWhenEventDetailsAbsent_thenDoNotInventLoginFailureDetails() {
        var event = createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID).toBuilder().clearDetails().build();

        var response = mapper.toResponse(createLogEntry(event));

        assertNull(response.details());
        assertEquals(TEST_EVENT_ID, response.eventId());
    }

    @Test
    void testWhenHistoryContainsMultipleEntries_thenPreserveTheirOrder() {
        var first = createLogEntry(createSecurityEvent(OTHER_EVENT_ID, TEST_TENANT_ID));
        var second = createLogEntry(createSecurityEvent(TEST_EVENT_ID, TEST_TENANT_ID));

        var result = mapper.toResponse(List.of(first, second));

        assertEquals(List.of(OTHER_EVENT_ID, TEST_EVENT_ID), result.stream().map(entry -> entry.eventId()).toList());
        result.forEach(entry -> assertInstanceOf(LoginFailedDetails.class, entry.details()));
    }

    @Test
    void testWhenStoredPayloadCorrupted_thenReportTheEntryInsteadOfReturningPartialData() {
        var entry = new LogEntry(TEST_EVENT_ID, OCCURRED_AT, EventType.EVENT_TYPE_LOGIN_FAILED.name(),
                TEST_SOURCE_SERVICE, TEST_TENANT_ID.toString(), null, INVALID_PROTOBUF);

        var exception = assertThrows(LogEntryReadException.class, () -> mapper.toResponse(entry));

        assertTrue(exception.getMessage().contains(TEST_EVENT_ID));
        assertInstanceOf(InvalidProtocolBufferException.class, exception.getCause());
    }
}
