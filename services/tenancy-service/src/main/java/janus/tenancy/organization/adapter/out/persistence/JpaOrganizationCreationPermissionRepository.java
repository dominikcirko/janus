package janus.tenancy.organization.adapter.out.persistence;

import janus.tenancy.organization.adapter.out.persistence.entity.OrganizationCreationPermissionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface JpaOrganizationCreationPermissionRepository
        extends JpaRepository<OrganizationCreationPermissionEntity, UUID> {
}
