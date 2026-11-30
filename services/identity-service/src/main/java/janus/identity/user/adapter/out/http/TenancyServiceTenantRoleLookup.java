package janus.identity.user.adapter.out.http;

import janus.common.tenancy.TenantRoleClient;
import janus.identity.user.application.port.out.TenantRoleLookup;
import janus.common.tenancy.TenantRole;
import lombok.RequiredArgsConstructor;

import java.util.Optional;
import java.util.UUID;

@RequiredArgsConstructor
public final class TenancyServiceTenantRoleLookup implements TenantRoleLookup {

    private final TenantRoleClient tenantRoleClient;

    @Override
    public Optional<TenantRole> findActiveRole(UUID tenantId, UUID userId) {
        return tenantRoleClient.findActiveRole(tenantId, userId);
    }
}
