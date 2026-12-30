package janus.tenancy.tenant.application.service;

import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.utils.SearchUtils;
import janus.tenancy.account.application.port.out.MemberAccountDirectory;
import janus.tenancy.account.application.port.usecase.model.MemberAccount;
import janus.tenancy.tenant.application.mapper.TenantMembershipMapper;
import janus.tenancy.tenant.application.port.out.TenantMembershipRepository;
import janus.tenancy.tenant.application.port.out.TenantRepository;
import janus.tenancy.tenant.application.port.usecase.TenantMembershipUseCase;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembership;
import janus.tenancy.tenant.application.port.usecase.model.AccessibleTenant;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembershipCreateInput;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembershipOutput;
import janus.tenancy.tenant.application.port.usecase.model.TenantMembershipUpdateInput;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import janus.common.tenancy.TenantRole;
import janus.common.tenancy.UserAuthority;
import janus.tenancy.organization.application.port.out.OrganizationMembershipRepository;
import janus.tenancy.organization.application.port.out.OrganizationCreationPermissionRepository;
import janus.tenancy.organization.domain.type.OrganizationRole;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembership;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TenantMembershipService implements TenantMembershipUseCase {

    private static final String TENANT = "Tenant";
    private static final String TENANT_MEMBERSHIP = "Tenant membership";
    private static final int MAX_QUERY_LENGTH = 320;

    private final TenantMembershipRepository repository;
    private final TenantRepository tenantRepository;
    private final OrganizationMembershipRepository organizationMembershipRepository;
    private final OrganizationCreationPermissionRepository creationPermissionRepository;
    private final TenantAccess tenantAccess;
    private final TenantMembershipMapper mapper;
    private final MemberAccountDirectory accounts;

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'TENANTS_WRITE')")
    @Transactional
    public TenantMembershipOutput createTenantMembership(UUID tenantId, TenantMembershipCreateInput input) {
        validateTenantId(tenantId);
        validateInput(input);
        lockTenant(tenantId);
        tenantAccess.requireMemberManagement(tenantId, null, input.role());

        if (repository.existsByTenantIdAndUserId(tenantId, input.userId())) {
            throw new ResourceAlreadyExistsException(TENANT_MEMBERSHIP, "userId", input.userId());
        }

        var organizationId = findOrganizationId(tenantId);
        if (!organizationMembershipRepository.existsByOrganizationIdAndUserId(organizationId, input.userId())) {
            throw new InvalidRequestException("Account must belong to the tenant's organization before it can be added");
        }
        var account = accounts.findAccounts(Set.of(input.userId())).get(input.userId());
        if (account == null || !account.active()) {
            throw new InvalidRequestException("A tenant member must have an active dashboard account");
        }

        var membership = mapper.toTenantMembership(tenantId, input);
        var savedMembership = repository.save(membership);

        return mapper.toOutput(savedMembership, account);
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'TENANTS_READ') and "
            + "@tenantAccess.canReadMembership(#membershipId, authentication)")
    @Transactional(readOnly = true)
    public TenantMembershipOutput getTenantMembership(UUID membershipId) {
        var membership = findTenantMembership(membershipId);

        return mapper.toOutput(membership, findAccount(membership.getUserId()));
    }

    @Override
    @Transactional(readOnly = true)
    public List<AccessibleTenant> getAccessibleTenants(UUID userId) {
        if (userId == null) {
            throw new InvalidRequestException("Tenant membership user id must not be null");
        }
        return repository.findAccessibleByUserId(userId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TenantRole> findActiveRole(UUID tenantId, UUID userId) {
        validateTenantId(tenantId);
        if (userId == null) {
            throw new InvalidRequestException("Tenant membership user id must not be null");
        }

        return repository.findByTenantIdAndUserId(tenantId, userId)
                .filter(TenantMembership::isActive)
                .map(TenantMembership::getRole);
    }

    @Override
    @Transactional(readOnly = true)
    public UserAuthority getUserAuthority(UUID tenantId, UUID userId) {
        validateTenantId(tenantId);
        if (userId == null) {
            throw new InvalidRequestException("User id must not be null");
        }

        var organizationId = tenantRepository.findOrganizationIdById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException(TENANT, "id", tenantId));
        var tenantRole = repository.findByTenantIdAndUserId(tenantId, userId)
                .filter(TenantMembership::isActive)
                .map(TenantMembership::getRole);
        boolean organizationAdministrator = organizationMembershipRepository
                .findByOrganizationIdAndUserId(organizationId, userId)
                .map(membership -> membership.getRole() == OrganizationRole.ADMIN
                        || membership.getRole() == OrganizationRole.OWNER)
                .orElse(false);

        return new UserAuthority(tenantRole, organizationAdministrator,
                creationPermissionRepository.existsByUserId(userId));
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'TENANTS_READ') and "
            + "@tenantAccess.canManageMembers(#tenantId, authentication)")
    @Transactional(readOnly = true)
    public List<TenantMembershipOutput> getTenantMemberships(UUID tenantId, String query) {
        validateTenantId(tenantId);
        var normalized = SearchUtils.normalizeQuery(query);

        var memberships = repository.findAllByTenantId(tenantId);
        if (memberships.isEmpty()) {
            return List.of();
        }
        var userIds = memberships.stream().map(TenantMembership::getUserId).collect(Collectors.toSet());
        var profiles = accounts.findAccounts(userIds);
        return memberships.stream()
                .map(membership -> mapper.toOutput(membership, requireAccount(profiles, membership.getUserId())))
                .filter(membership -> SearchUtils.matches(normalized, membership.displayName(), membership.email()))
                .toList();
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'TENANTS_READ') and "
            + "@tenantAccess.canManageMembers(#tenantId, authentication)")
    @Transactional(readOnly = true)
    public List<MemberAccount> getMemberCandidates(UUID tenantId, String query) {
        validateTenantId(tenantId);
        if (query == null || query.isBlank()) {
            return List.of();
        }
        var normalized = query.strip();
        if (normalized.length() > MAX_QUERY_LENGTH) {
            throw new InvalidRequestException("Account search must not exceed " + MAX_QUERY_LENGTH + " characters");
        }
        var organizationId = findOrganizationId(tenantId);
        var existing = repository.findAllByTenantId(tenantId).stream()
                .map(TenantMembership::getUserId).collect(Collectors.toSet());
        var eligible = organizationMembershipRepository.findAllByOrganizationId(organizationId).stream()
                .map(OrganizationMembership::getUserId).filter(userId -> !existing.contains(userId))
                .collect(Collectors.toSet());
        return accounts.searchAccounts(eligible, normalized);
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'TENANTS_WRITE')")
    @Transactional
    public TenantMembershipOutput updateTenantMembership(UUID membershipId, TenantMembershipUpdateInput input) {
        validateUpdateInput(input);

        var tenantId = findTenantId(membershipId);
        lockTenant(tenantId);
        var membership = findTenantMembership(membershipId);
        tenantAccess.requireMemberManagement(tenantId, membership.getRole(), input.role());
        if (input.role() != TenantRole.OWNER) {
            ensureActiveOwnerRemains(membership);
        }
        var account = findAccount(membership.getUserId());
        var updatedMembership = mapper.toUpdatedTenantMembership(membership, input);
        var savedMembership = repository.save(updatedMembership);

        return mapper.toOutput(savedMembership, account);
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'TENANTS_WRITE')")
    @Transactional
    public TenantMembershipOutput changeTenantMembershipStatus(UUID membershipId, TenantMembershipStatus status) {
        if (status == null) {
            throw new InvalidRequestException("Tenant membership status must not be null");
        }

        var tenantId = findTenantId(membershipId);
        lockTenant(tenantId);
        var membership = findTenantMembership(membershipId);
        tenantAccess.requireMemberManagement(tenantId, membership.getRole(), membership.getRole());
        if (status != TenantMembershipStatus.ACTIVE) {
            ensureActiveOwnerRemains(membership);
        }
        var account = findAccount(membership.getUserId());
        var updatedMembership = mapper.withUpdatedStatus(membership, status);
        var savedMembership = repository.save(updatedMembership);

        return mapper.toOutput(savedMembership, account);
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'TENANTS_WRITE')")
    @Transactional
    public void deleteTenantMembership(UUID membershipId) {
        var tenantId = findTenantId(membershipId);
        lockTenant(tenantId);
        var membership = findTenantMembership(membershipId);
        tenantAccess.requireMemberManagement(tenantId, membership.getRole(), membership.getRole());
        ensureActiveOwnerRemains(membership);
        repository.deleteById(membershipId);
    }

    private TenantMembership findTenantMembership(UUID membershipId) {
        return repository.findById(membershipId)
                .orElseThrow(() -> new ResourceNotFoundException(TENANT_MEMBERSHIP, "id", membershipId));
    }

    private UUID findOrganizationId(UUID tenantId) {
        return tenantRepository.findOrganizationIdById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException(TENANT, "id", tenantId));
    }

    private MemberAccount findAccount(UUID userId) {
        return requireAccount(accounts.findAccounts(Set.of(userId)), userId);
    }

    private MemberAccount requireAccount(Map<UUID, MemberAccount> profiles, UUID userId) {
        var account = profiles.get(userId);
        if (account == null) {
            throw new InvalidServiceResponseException("A membership references a dashboard account that is unavailable");
        }
        return account;
    }

    private UUID findTenantId(UUID membershipId) {
        return repository.findTenantIdById(membershipId)
                .orElseThrow(() -> new ResourceNotFoundException(TENANT_MEMBERSHIP, "id", membershipId));
    }

    private void lockTenant(UUID tenantId) {
        // Serialize membership changes before checking authority or counting active owners.
        tenantRepository.findByIdForUpdate(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException(TENANT, "id", tenantId));
    }

    private void ensureActiveOwnerRemains(TenantMembership membership) {
        if (membership.isActive() && membership.getRole() == TenantRole.OWNER
                && repository.countByTenantIdAndRoleAndStatus(
                        membership.getTenantId(), TenantRole.OWNER, TenantMembershipStatus.ACTIVE) <= 1) {
            throw new ForbiddenException("The last active tenant owner cannot be removed, demoted or suspended");
        }
    }

    private void validateTenantId(UUID tenantId) {
        if (tenantId == null) {
            throw new InvalidRequestException("Tenant id must not be null");
        }
    }

    private void validateInput(TenantMembershipCreateInput input) {
        if (input == null) {
            throw new InvalidRequestException("Tenant membership input must not be null");
        }

        if (input.userId() == null) {
            throw new InvalidRequestException("Tenant membership user id must not be null");
        }

        validateMutableFields(input.role(), input.metadata());
    }

    private void validateUpdateInput(TenantMembershipUpdateInput input) {
        if (input == null) {
            throw new InvalidRequestException("Tenant membership update input must not be null");
        }

        validateMutableFields(input.role(), input.metadata());
    }

    private void validateMutableFields(TenantRole role, Map<String, Object> metadata) {
        if (role == null) {
            throw new InvalidRequestException("Tenant membership role must not be null");
        }

        if (metadata == null) {
            throw new InvalidRequestException("Tenant membership metadata must not be null");
        }
    }
}
