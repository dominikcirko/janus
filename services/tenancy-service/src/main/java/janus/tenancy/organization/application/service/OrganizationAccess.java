package janus.tenancy.organization.application.service;

import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.tenancy.organization.application.port.out.OrganizationCreationPermissionRepository;
import janus.tenancy.organization.application.port.out.OrganizationMembershipRepository;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembership;
import janus.tenancy.organization.domain.type.OrganizationPermission;
import janus.tenancy.organization.domain.type.OrganizationRole;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.UUID;

@Service("organizationAccess")
@RequiredArgsConstructor
public class OrganizationAccess {

    private final OrganizationMembershipRepository membershipRepository;
    private final OrganizationCreationPermissionRepository creationPermissionRepository;

    public boolean canCreate(Authentication authentication) {
        return authentication != null && authentication.isAuthenticated()
                && authentication.getPrincipal() instanceof UUID userId
                && creationPermissionRepository.existsByUserId(userId);
    }

    public boolean canRead(UUID organizationId, Authentication authentication) {
        return findMembership(organizationId, authentication).isPresent();
    }

    public boolean canManageSettings(UUID organizationId, Authentication authentication) {
        return findMembership(organizationId, authentication)
                .map(membership -> membership.getRole().hasPermission(OrganizationPermission.MANAGE_SETTINGS))
                .orElse(false);
    }

    public boolean canManageTenants(UUID organizationId, Authentication authentication) {
        return findMembership(organizationId, authentication)
                .map(membership -> membership.getRole().hasPermission(OrganizationPermission.MANAGE_TENANTS))
                .orElse(false);
    }

    public boolean isOwner(UUID organizationId, Authentication authentication) {
        return findMembership(organizationId, authentication)
                .map(membership -> membership.getRole() == OrganizationRole.OWNER)
                .orElse(false);
    }

    public boolean canReadMembership(UUID membershipId, Authentication authentication) {
        return membershipRepository.findOrganizationIdById(membershipId)
                .map(organizationId -> canRead(organizationId, authentication))
                .orElse(false);
    }

    public void requireOwner(UUID organizationId) {
        if (!isOwner(organizationId, SecurityContextHolder.getContext().getAuthentication())) {
            throw new ForbiddenException("Organization owner access is required");
        }
    }

    public UUID currentUserId() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof UUID userId)) {
            throw new ForbiddenException("An authenticated user is required");
        }
        return userId;
    }

    private Optional<OrganizationMembership> findMembership(UUID organizationId, Authentication authentication) {
        if (organizationId == null || authentication == null || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof UUID userId)) {
            return Optional.empty();
        }
        return membershipRepository.findByOrganizationIdAndUserId(organizationId, userId);
    }
}
