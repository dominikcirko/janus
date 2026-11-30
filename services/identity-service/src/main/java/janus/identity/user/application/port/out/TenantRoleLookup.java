package janus.identity.user.application.port.out;

import janus.common.tenancy.TenantRole;

import java.util.Optional;
import java.util.UUID;

public interface TenantRoleLookup {

    Optional<TenantRole> findActiveRole(UUID tenantId, UUID userId);
}
