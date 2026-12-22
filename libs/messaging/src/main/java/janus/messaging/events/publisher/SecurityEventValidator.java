package janus.messaging.events.publisher;

import com.google.protobuf.Timestamp;
import janus.messaging.events.publisher.exception.InvalidSecurityEventException;
import janus.events.authentication.v1.LoginFailureReason;
import janus.events.v1.ActorType;
import janus.events.v1.SecurityEvent;
import janus.events.v1.TargetType;

import java.time.Instant;
import java.util.concurrent.TimeUnit;

public final class SecurityEventValidator {

    private static final long MIN_TIMESTAMP_SECONDS = Instant.parse("0001-01-01T00:00:00Z").getEpochSecond();
    private static final long MAX_TIMESTAMP_SECONDS = Instant.parse("9999-12-31T23:59:59Z").getEpochSecond();
    private static final long NANOS_PER_SECOND = TimeUnit.SECONDS.toNanos(1);

    private SecurityEventValidator() {
    }

    public static void validate(SecurityEvent event) {
        if (event == null) {
            throw new InvalidSecurityEventException("Security event is required");
        }

        validateMetadata(event);
        validateActor(event);
        validateTarget(event);
        validateEventDetails(event);
    }

    private static void validateMetadata(SecurityEvent event) {
        requireText(event.getEventId(), "event_id");
        requireText(event.getSourceService(), "source_service");
        if (!event.hasOccurredAt() || !isValidTimestamp(event.getOccurredAt())) {
            throw new InvalidSecurityEventException("occurred_at must be a valid Protobuf timestamp");
        }
        if (!event.hasTenantId() && !event.hasOrganizationId()) {
            throw new InvalidSecurityEventException("Security event requires a tenant_id or organization_id");
        }
        if (event.hasTenantId()) {
            requireText(event.getTenantId(), "tenant_id");
        }
        if (event.hasOrganizationId()) {
            requireText(event.getOrganizationId(), "organization_id");
        }
        if (event.hasClientId()) {
            requireText(event.getClientId(), "client_id");
        }
        if (event.hasCorrelationId()) {
            requireText(event.getCorrelationId(), "correlation_id");
        }
    }

    private static void validateActor(SecurityEvent event) {
        if (event.hasActor()) {
            var actor = event.getActor();
            if (actor.getType() == ActorType.ACTOR_TYPE_UNSPECIFIED || actor.getType() == ActorType.UNRECOGNIZED) {
                throw new InvalidSecurityEventException("actor.type must be a supported actor type");
            }
            if (actor.hasId()) {
                requireText(actor.getId(), "actor.id");
            }
        }
    }

    private static void validateTarget(SecurityEvent event) {
        if (event.hasTarget()) {
            var target = event.getTarget();
            if (target.getType() == TargetType.TARGET_TYPE_UNSPECIFIED || target.getType() == TargetType.UNRECOGNIZED) {
                throw new InvalidSecurityEventException("target.type must be a supported target type");
            }
            if (target.hasId()) {
                requireText(target.getId(), "target.id");
            }
        }
    }

    @SuppressWarnings("java:S1301") // todo: remove when we cover 3+ cases
    private static void validateEventDetails(SecurityEvent event) {
        switch (event.getEventType()) {
            case EVENT_TYPE_LOGIN_FAILED -> {
                if (!event.hasTenantId()) {
                    throw new InvalidSecurityEventException("Failed login events require a tenant_id");
                }
                if (!event.hasLoginFailed()) {
                    throw new InvalidSecurityEventException("LOGIN_FAILED requires login_failed details");
                }
                var reason = event.getLoginFailed().getReason();
                if (reason == LoginFailureReason.LOGIN_FAILURE_REASON_UNSPECIFIED
                        || reason == LoginFailureReason.UNRECOGNIZED) {
                    throw new InvalidSecurityEventException("login_failed.reason must be a supported failure reason");
                }
            }
            default -> throw new InvalidSecurityEventException("event_type must be a supported event type");
        }
    }

    private static boolean isValidTimestamp(Timestamp timestamp) {
        return timestamp.getSeconds() >= MIN_TIMESTAMP_SECONDS && timestamp.getSeconds() <= MAX_TIMESTAMP_SECONDS
                && timestamp.getNanos() >= 0 && timestamp.getNanos() < NANOS_PER_SECOND;
    }

    private static void requireText(String value, String field) {
        if (value.isBlank()) {
            throw new InvalidSecurityEventException(field + " must not be blank");
        }
    }
}
