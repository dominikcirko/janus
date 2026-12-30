package janus.tenancy.tenant.application.port.usecase;

import janus.tenancy.tenant.application.port.usecase.model.TenantMembershipCreateInput;
import janus.tenancy.tenant.application.port.usecase.model.AccessibleTenant;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembershipOutput;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembershipUpdateInput;
import janus.tenancy.account.application.port.usecase.model.MemberAccount;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import janus.common.tenancy.TenantRole;
import janus.common.tenancy.UserAuthority;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TenantMembershipUseCase {

    TenantMembershipOutput createTenantMembership(UUID tenantId, TenantMembershipCreateInput input);
    TenantMembershipOutput getTenantMembership(UUID membershipId);
    Optional<TenantRole> findActiveRole(UUID tenantId, UUID userId);
    UserAuthority getUserAuthority(UUID tenantId, UUID userId);
    List<AccessibleTenant> getAccessibleTenants(UUID userId);
    List<TenantMembershipOutput> getTenantMemberships(UUID tenantId, String query);
    List<MemberAccount> getMemberCandidates(UUID tenantId, String query);
    TenantMembershipOutput updateTenantMembership(UUID membershipId, TenantMembershipUpdateInput input);
    TenantMembershipOutput changeTenantMembershipStatus(UUID membershipId, TenantMembershipStatus status);
    void deleteTenantMembership(UUID membershipId);
}
