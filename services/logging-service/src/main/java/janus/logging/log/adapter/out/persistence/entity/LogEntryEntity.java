package janus.logging.log.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import janus.common.AbstractEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.SuperBuilder;

import java.time.Instant;

@Entity
@Getter
@SuperBuilder
@NoArgsConstructor
@Table(name = "log_entry")
public class LogEntryEntity extends AbstractEntity {

    @Column(name = "event_id", nullable = false, updatable = false, columnDefinition = "text")
    private String eventId;

    @Column(name = "occurred_at", nullable = false, updatable = false)
    private Instant occurredAt;

    @Column(name = "event_type", nullable = false, updatable = false, columnDefinition = "text")
    private String eventType;

    @Column(name = "source_service", nullable = false, updatable = false, columnDefinition = "text")
    private String sourceService;

    @Column(name = "tenant_id", updatable = false, columnDefinition = "text")
    private String tenantId;

    @Column(name = "organization_id", updatable = false, columnDefinition = "text")
    private String organizationId;

    @Column(nullable = false, updatable = false, columnDefinition = "bytea")
    private byte[] payload;
}
