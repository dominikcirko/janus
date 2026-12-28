package janus.tenancy.onboarding.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import janus.common.AbstractMappedIdEntity;
import janus.tenancy.tenant.domain.type.TenantEnvironment;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.SuperBuilder;

import java.util.UUID;

@Entity
@Getter
@SuperBuilder
@NoArgsConstructor
@Table(name = "organization_onboarding")
public class OrganizationOnboardingEntity extends AbstractMappedIdEntity {

    @Column(name = "organization_id", nullable = false)
    private UUID organizationId;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "console_client_id", nullable = false)
    private UUID consoleClientId;

    @Column(name = "owner_id", nullable = true)
    private UUID ownerId;

    @Column(name = "organization_name", nullable = false)
    private String organizationName;

    @Column(name = "organization_slug", nullable = false)
    private String organizationSlug;

    @Column(name = "tenant_name", nullable = false)
    private String tenantName;

    @Column(name = "tenant_slug", nullable = false)
    private String tenantSlug;

    @Enumerated(EnumType.STRING)
    @Column(name = "environment", nullable = false, length = 32)
    private TenantEnvironment environment;

    @Column(name = "owner_email", nullable = false)
    private String ownerEmail;

    @Column(name = "issuer", nullable = false, columnDefinition = "TEXT")
    private String issuer;

}
