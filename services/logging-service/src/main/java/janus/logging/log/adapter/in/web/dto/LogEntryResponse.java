package janus.logging.log.adapter.in.web.dto;

import janus.logging.log.adapter.in.web.dto.details.LogEventDetails;

import java.time.Instant;

public record LogEntryResponse(String eventId, Instant occurredAt, String eventType, String sourceService,
                               String tenantId, String organizationId, String actorType, String actorId,
                               String targetType, String targetId, String clientId, String correlationId,
                               String ipAddress, String userAgent, String message, LogEventDetails details) {
}
