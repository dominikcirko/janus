package janus.tenancy.tenant.application.port.out;

import janus.tenancy.tenant.application.port.usecase.model.TenantMembership;
import janus.tenancy.tenant.application.port.usecase.model.AccessibleTenant;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import janus.common.tenancy.TenantRole;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantMembershipRepository {

    TenantMembership save(TenantMembership membership);
    Optional<TenantMembership> findById(UUID id);
    Optional<UUID> findTenantIdById(UUID id);
    long countByTenantIdAndRoleAndStatus(UUID tenantId, TenantRole role, TenantMembershipStatus status);
    Optional<TenantMembership> findByTenantIdAndUserId(UUID tenantId, UUID userId);
    List<TenantMembership> findAllByTenantId(UUID tenantId);
    List<AccessibleTenant> findAccessibleByUserId(UUID userId);
    boolean existsByTenantIdAndUserId(UUID tenantId, UUID userId);
    void deleteById(UUID id);
}
