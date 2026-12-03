package janus.tenancy.organization.adapter.out.persistence.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import janus.common.AbstractMappedIdEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.SuperBuilder;

@Entity
@Getter
@SuperBuilder
@NoArgsConstructor
@Table(name = "organization_creation_permission")
public class OrganizationCreationPermissionEntity extends AbstractMappedIdEntity {
}
