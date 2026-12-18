package janus.messaging.events.testdata;

import com.google.protobuf.Timestamp;
import janus.events.authentication.v1.LoginFailed;
import janus.events.authentication.v1.LoginFailureReason;
import janus.events.v1.ActorType;
import janus.events.v1.EventActor;
import janus.events.v1.EventType;
import janus.events.v1.SecurityEvent;

import java.time.Instant;

public final class SecurityEventTestDataFactory {

    public static final String EVENT_ID = "00000000-0000-0000-0000-000000000001";
    public static final String OTHER_EVENT_ID = "00000000-0000-0000-0000-000000000002";
    public static final String TENANT_ID = "00000000-0000-0000-0000-000000000003";
    public static final String ORGANIZATION_ID = "00000000-0000-0000-0000-000000000004";
    public static final String EVENT_MESSAGE_TYPE = SecurityEvent.getDescriptor().getFullName();
    private static final String SOURCE_SERVICE = "authorization-server";
    private static final String CLIENT_ID = "test-client";
    private static final String CORRELATION_ID = "authorization-attempt";
    private static final String FAILURE_MESSAGE = "Login failed: invalid credentials";
    private static final Instant OCCURRED_AT = Instant.parse("2026-12-18T12:00:00Z");

    private SecurityEventTestDataFactory() {
    }

    public static SecurityEvent createSecurityEvent() {
        return SecurityEvent.newBuilder()
                .setEventId(EVENT_ID)
                .setOccurredAt(Timestamp.newBuilder()
                        .setSeconds(OCCURRED_AT.getEpochSecond()).setNanos(OCCURRED_AT.getNano()))
                .setSourceService(SOURCE_SERVICE)
                .setEventType(EventType.EVENT_TYPE_LOGIN_FAILED)
                .setTenantId(TENANT_ID)
                .setClientId(CLIENT_ID)
                .setCorrelationId(CORRELATION_ID)
                .setActor(EventActor.newBuilder().setType(ActorType.ACTOR_TYPE_ANONYMOUS))
                .setLoginFailed(LoginFailed.newBuilder()
                        .setReason(LoginFailureReason.LOGIN_FAILURE_REASON_INVALID_CREDENTIALS))
                .setMessage(FAILURE_MESSAGE)
                .build();
    }
}
