package janus.logging.log.application.port.usecase.model;

import java.time.Instant;

public record LogEntry(String eventId, Instant occurredAt, String eventType, String sourceService,
                       String tenantId, String organizationId, byte[] payload) {

    public LogEntry {
        payload = payload.clone();
    }

    @Override
    public byte[] payload() {
        return payload.clone();
    }
}
