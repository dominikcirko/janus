package janus.logging.log.application.port.usecase.model;

import org.jspecify.annotations.NonNull;

import java.time.Instant;
import java.util.Arrays;
import java.util.Objects;

public record LogEntry(String eventId, Instant occurredAt, String eventType, String sourceService,
                       String tenantId, String organizationId, byte[] payload) {

    public LogEntry {
        payload = payload.clone();
    }

    @Override
    public byte[] payload() {
        return payload.clone();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LogEntry(
                var otherEventId, var otherOccurredAt, var otherEventType, var otherSourceService,
                var otherTenantId, var otherOrganizationId, var otherPayload)
                && Objects.equals(eventId, otherEventId)
                && Objects.equals(occurredAt, otherOccurredAt)
                && Objects.equals(eventType, otherEventType)
                && Objects.equals(sourceService, otherSourceService)
                && Objects.equals(tenantId, otherTenantId)
                && Objects.equals(organizationId, otherOrganizationId)
                && Arrays.equals(payload, otherPayload);
    }

    @Override
    public int hashCode() {
        return Objects.hash(eventId, occurredAt, eventType, sourceService, tenantId, organizationId,
                Arrays.hashCode(payload));
    }

    @Override
    public @NonNull String toString() {
        return "LogEntry[eventId=" + eventId + ", occurredAt=" + occurredAt + ", eventType=" + eventType
                + ", sourceService=" + sourceService + ", tenantId=" + tenantId + ", organizationId=" + organizationId
                + ", payload=" + Arrays.toString(payload) + "]";
    }
}
