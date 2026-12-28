package janus.identity.onboarding.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import janus.common.AbstractMappedIdEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.SuperBuilder;
import org.hibernate.annotations.TenantId;

import java.util.UUID;

@Entity
@Getter
@SuperBuilder
@NoArgsConstructor
@Table(name = "organization_owner_registration")
public class OrganizationOwnerRegistrationEntity extends AbstractMappedIdEntity {

    @TenantId
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "email", nullable = false, updatable = false, length = 320)
    private String email;

    @Column(name = "display_name", updatable = false)
    private String displayName;
}
