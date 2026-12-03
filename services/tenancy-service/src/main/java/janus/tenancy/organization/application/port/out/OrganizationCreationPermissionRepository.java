package janus.tenancy.organization.application.port.out;

import java.util.UUID;

public interface OrganizationCreationPermissionRepository {

    void grant(UUID userId);

    boolean existsByUserId(UUID userId);
}
