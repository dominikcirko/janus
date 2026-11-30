package janus.identity.user.application.port.out;

import janus.identity.user.domain.type.TenantRole;

import java.util.Optional;
import java.util.UUID;

public interface TenantRoleLookup {

    Optional<TenantRole> findActiveRole(UUID tenantId, UUID userId);
}
