package janus.logging.log.testdata;

import com.google.protobuf.Timestamp;
import janus.events.authentication.v1.LoginFailed;
import janus.events.authentication.v1.LoginFailureReason;
import janus.events.v1.ActorType;
import janus.events.v1.EventActor;
import janus.events.v1.EventType;
import janus.events.v1.RequestContext;
import janus.events.v1.SecurityEvent;
import janus.logging.log.application.port.usecase.model.LogEntry;

import java.time.Instant;
import java.util.UUID;

public final class LogEntryTestDataFactory {

    public static final UUID TEST_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    public static final UUID OTHER_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    public static final UUID TEST_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    public static final String TEST_EVENT_ID = "00000000-0000-0000-0000-000000000004";
    public static final String OTHER_EVENT_ID = "00000000-0000-0000-0000-000000000005";
    public static final String THIRD_EVENT_ID = "00000000-0000-0000-0000-000000000006";
    public static final String TEST_SOURCE_SERVICE = "authorization-server";
    public static final String TEST_CLIENT_ID = "test-client";
    public static final String TEST_CORRELATION_ID = "authorization-attempt";
    public static final String TEST_IP_ADDRESS = "203.0.113.42";
    public static final String TEST_USER_AGENT = "Janus test client";
    public static final String TEST_MESSAGE = "Login failed: invalid credentials";
    public static final Instant OCCURRED_AT = Instant.parse("2026-12-21T12:00:00.123456Z");

    private LogEntryTestDataFactory() {
    }

    public static SecurityEvent createSecurityEvent(String eventId, UUID tenantId) {
        return SecurityEvent.newBuilder()
                .setEventId(eventId)
                .setOccurredAt(Timestamp.newBuilder()
                        .setSeconds(OCCURRED_AT.getEpochSecond()).setNanos(OCCURRED_AT.getNano()))
                .setEventType(EventType.EVENT_TYPE_LOGIN_FAILED)
                .setSourceService(TEST_SOURCE_SERVICE)
                .setTenantId(tenantId.toString())
                .setClientId(TEST_CLIENT_ID)
                .setCorrelationId(TEST_CORRELATION_ID)
                .setActor(EventActor.newBuilder().setType(ActorType.ACTOR_TYPE_ANONYMOUS))
                .setRequestContext(RequestContext.newBuilder()
                        .setIpAddress(TEST_IP_ADDRESS).setUserAgent(TEST_USER_AGENT))
                .setLoginFailed(LoginFailed.newBuilder()
                        .setReason(LoginFailureReason.LOGIN_FAILURE_REASON_INVALID_CREDENTIALS))
                .setMessage(TEST_MESSAGE)
                .build();
    }

    public static LogEntry createLogEntry(SecurityEvent event) {
        return new LogEntry(event.getEventId(),
                Instant.ofEpochSecond(event.getOccurredAt().getSeconds(), event.getOccurredAt().getNanos()),
                event.getEventType().name(), event.getSourceService(),
                event.hasTenantId() ? event.getTenantId() : null,
                event.hasOrganizationId() ? event.getOrganizationId() : null, event.toByteArray());
    }
}
