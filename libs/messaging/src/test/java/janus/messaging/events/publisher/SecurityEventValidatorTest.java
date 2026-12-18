package janus.messaging.events.publisher;

import com.google.protobuf.Timestamp;
import janus.events.authentication.v1.LoginFailed;
import janus.events.authentication.v1.LoginFailureReason;
import janus.events.v1.ActorType;
import janus.events.v1.EventActor;
import janus.events.v1.EventTarget;
import janus.events.v1.SecurityEvent;
import janus.events.v1.TargetType;
import janus.messaging.events.publisher.exception.InvalidSecurityEventException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import static janus.messaging.events.testdata.SecurityEventTestDataFactory.ORGANIZATION_ID;
import static janus.messaging.events.testdata.SecurityEventTestDataFactory.createSecurityEvent;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityEventValidatorTest {

    private static final String BLANK_VALUE = " \t\n";
    private static final String TENANT_ID_FIELD = "tenant_id";
    private static final String OCCURRED_AT_FIELD = "occurred_at";
    private static final String EVENT_TYPE_FIELD = "event_type";
    private static final String ACTOR_TYPE_FIELD = "actor.type";
    private static final String TARGET_TYPE_FIELD = "target.type";
    private static final String FAILURE_REASON_FIELD = "login_failed.reason";
    private static final int UNKNOWN_ENUM_VALUE = 999;
    private static final int ONE_NANOSECOND = 1;
    private static final int NANOS_PER_SECOND = 1_000_000_000;
    private static final long ONE_SECOND = 1;
    private static final long MIN_TIMESTAMP_SECONDS = Instant.parse("0001-01-01T00:00:00Z").getEpochSecond();
    private static final long MAX_TIMESTAMP_SECONDS = Instant.parse("9999-12-31T23:59:59Z").getEpochSecond();
    private static final List<LoginFailureReason> SUPPORTED_REASONS = List.of(
            LoginFailureReason.LOGIN_FAILURE_REASON_INVALID_CREDENTIALS,
            LoginFailureReason.LOGIN_FAILURE_REASON_RATE_LIMITED);
    private static final List<Timestamp> VALID_TIMESTAMPS = List.of(
            Timestamp.newBuilder().setSeconds(MIN_TIMESTAMP_SECONDS).build(),
            Timestamp.newBuilder().setSeconds(MAX_TIMESTAMP_SECONDS).setNanos(NANOS_PER_SECOND - ONE_NANOSECOND).build());
    private static final List<Timestamp> INVALID_TIMESTAMPS = List.of(
            Timestamp.newBuilder().setSeconds(MIN_TIMESTAMP_SECONDS - ONE_SECOND).build(),
            Timestamp.newBuilder().setSeconds(MAX_TIMESTAMP_SECONDS + ONE_SECOND).build(),
            Timestamp.newBuilder().setNanos(-ONE_NANOSECOND).build(),
            Timestamp.newBuilder().setNanos(NANOS_PER_SECOND).build());

    @ParameterizedTest
    @FieldSource("SUPPORTED_REASONS")
    void testWhenFailureReasonSupported_thenAcceptEvent(LoginFailureReason reason) {
        var event = createSecurityEvent().toBuilder()
                .setLoginFailed(LoginFailed.newBuilder().setReason(reason)).build();

        assertDoesNotThrow(() -> SecurityEventValidator.validate(event));
    }

    @ParameterizedTest
    @MethodSource("invalidEvents")
    void testWhenRequiredDataInvalid_thenRejectWithRelevantField(SecurityEvent event, String field) {
        var exception = assertThrows(InvalidSecurityEventException.class,
                () -> SecurityEventValidator.validate(event));

        assertTrue(exception.getMessage().contains(field));
    }

    @ParameterizedTest
    @FieldSource("VALID_TIMESTAMPS")
    void testWhenTimestampAtSupportedBoundary_thenAcceptEvent(Timestamp timestamp) {
        var event = createSecurityEvent().toBuilder().setOccurredAt(timestamp).build();

        assertDoesNotThrow(() -> SecurityEventValidator.validate(event));
    }

    @ParameterizedTest
    @FieldSource("INVALID_TIMESTAMPS")
    void testWhenTimestampOutOfRange_thenRejectEvent(Timestamp timestamp) {
        var event = createSecurityEvent().toBuilder().setOccurredAt(timestamp).build();

        var exception = assertThrows(InvalidSecurityEventException.class,
                () -> SecurityEventValidator.validate(event));

        assertTrue(exception.getMessage().contains(OCCURRED_AT_FIELD));
    }

    @Test
    void testWhenEventMissing_thenRejectEvent() {
        assertThrows(InvalidSecurityEventException.class, () -> SecurityEventValidator.validate(null));
    }

    @Test
    void testWhenOptionalDataMissing_thenAcceptEvent() {
        var event = createSecurityEvent().toBuilder()
                .clearActor().clearClientId().clearCorrelationId().clearMessage().build();

        assertDoesNotThrow(() -> SecurityEventValidator.validate(event));
    }

    private static Stream<Arguments> invalidEvents() {
        var event = createSecurityEvent();
        return Stream.of(
                Arguments.of(event.toBuilder().clearEventId().build(), "event_id"),
                Arguments.of(event.toBuilder().setSourceService(BLANK_VALUE).build(), "source_service"),
                Arguments.of(event.toBuilder().clearOccurredAt().build(), OCCURRED_AT_FIELD),
                Arguments.of(event.toBuilder().clearTenantId().build(), TENANT_ID_FIELD),
                Arguments.of(event.toBuilder().clearTenantId().setOrganizationId(ORGANIZATION_ID).build(), TENANT_ID_FIELD),
                Arguments.of(event.toBuilder().setTenantId(BLANK_VALUE).build(), TENANT_ID_FIELD),
                Arguments.of(event.toBuilder().setOrganizationId(BLANK_VALUE).build(), "organization_id"),
                Arguments.of(event.toBuilder().setClientId(BLANK_VALUE).build(), "client_id"),
                Arguments.of(event.toBuilder().setCorrelationId(BLANK_VALUE).build(), "correlation_id"),
                Arguments.of(event.toBuilder().clearEventType().build(), EVENT_TYPE_FIELD),
                Arguments.of(event.toBuilder().setEventTypeValue(UNKNOWN_ENUM_VALUE).build(), EVENT_TYPE_FIELD),
                Arguments.of(event.toBuilder().setActor(EventActor.newBuilder()).build(), ACTOR_TYPE_FIELD),
                Arguments.of(event.toBuilder().setActor(EventActor.newBuilder()
                        .setTypeValue(UNKNOWN_ENUM_VALUE)).build(), ACTOR_TYPE_FIELD),
                Arguments.of(event.toBuilder().setActor(EventActor.newBuilder()
                        .setType(ActorType.ACTOR_TYPE_USER).setId(BLANK_VALUE)).build(), "actor.id"),
                Arguments.of(event.toBuilder().setTarget(EventTarget.newBuilder()).build(), TARGET_TYPE_FIELD),
                Arguments.of(event.toBuilder().setTarget(EventTarget.newBuilder()
                        .setTypeValue(UNKNOWN_ENUM_VALUE)).build(), TARGET_TYPE_FIELD),
                Arguments.of(event.toBuilder().setTarget(EventTarget.newBuilder()
                        .setType(TargetType.TARGET_TYPE_USER).setId(BLANK_VALUE)).build(), "target.id"),
                Arguments.of(event.toBuilder().clearLoginFailed().build(), "login_failed"),
                Arguments.of(event.toBuilder().setLoginFailed(LoginFailed.newBuilder()).build(), FAILURE_REASON_FIELD),
                Arguments.of(event.toBuilder().setLoginFailed(LoginFailed.newBuilder()
                        .setReasonValue(UNKNOWN_ENUM_VALUE)).build(), FAILURE_REASON_FIELD));
    }
}
