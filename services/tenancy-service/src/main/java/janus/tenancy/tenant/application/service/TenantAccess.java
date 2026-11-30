package janus.tenancy.tenant.application.service;

import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.tenancy.tenant.application.port.out.TenantMembershipRepository;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembership;
import janus.tenancy.tenant.domain.type.TenantPermission;
import janus.tenancy.tenant.domain.type.TenantRole;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service("tenantAccess")
@RequiredArgsConstructor
public class TenantAccess {

    private final TenantMembershipRepository membershipRepository;

    public boolean canRead(UUID tenantId, Authentication authentication) {
        return findMembership(tenantId, authentication).isPresent();
    }

    public boolean canManageSettings(UUID tenantId, Authentication authentication) {
        return findMembership(tenantId, authentication)
                .map(membership -> membership.getRole().hasPermission(TenantPermission.MANAGE_SETTINGS))
                .orElse(false);
    }

    public boolean canManageMembers(UUID tenantId, Authentication authentication) {
        return findMembership(tenantId, authentication)
                .map(membership -> membership.getRole().hasPermission(TenantPermission.MANAGE_MEMBERS))
                .orElse(false);
    }

    public boolean isOwner(UUID tenantId, Authentication authentication) {
        return findMembership(tenantId, authentication)
                .map(membership -> membership.getRole() == TenantRole.OWNER)
                .orElse(false);
    }

    public boolean canReadMembership(UUID membershipId, Authentication authentication) {
        return membershipRepository.findById(membershipId)
                .map(membership -> canManageMembers(membership.getTenantId(), authentication)
                        || (membership.isActive() && authentication != null && authentication.isAuthenticated()
                        && membership.getUserId().equals(authentication.getPrincipal())))
                .orElse(false);
    }

    public void requireOwner(UUID tenantId) {
        if (!isOwner(tenantId, SecurityContextHolder.getContext().getAuthentication())) {
            throw new ForbiddenException("Tenant owner access is required");
        }
    }

    public void requireMemberManagement(UUID tenantId, TenantRole currentRole, TenantRole requestedRole) {
        var callerRole = findMembership(tenantId, SecurityContextHolder.getContext().getAuthentication())
                .map(TenantMembership::getRole)
                .orElseThrow(() -> new ForbiddenException("Tenant member management access is required"));
        if (callerRole == TenantRole.OWNER) {
            return;
        }
        if (!callerRole.hasPermission(TenantPermission.MANAGE_MEMBERS)
                || (currentRole != null && currentRole != TenantRole.MEMBER)
                || requestedRole != TenantRole.MEMBER) {
            throw new ForbiddenException("Only tenant owners can manage admin or owner memberships");
        }
    }

    private Optional<TenantMembership> findMembership(UUID tenantId, Authentication authentication) {
        if (tenantId == null || authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof UUID userId)) {
            return Optional.empty();
        }
        return membershipRepository.findByTenantIdAndUserId(tenantId, userId)
                .filter(TenantMembership::isActive);
    }
}
