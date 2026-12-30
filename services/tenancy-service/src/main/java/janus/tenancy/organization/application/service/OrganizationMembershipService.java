package janus.tenancy.organization.application.service;

import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.common.utils.SearchUtils;
import janus.tenancy.account.application.port.out.MemberAccountDirectory;
import janus.tenancy.account.application.port.usecase.model.MemberAccount;
import janus.tenancy.organization.application.mapper.OrganizationMembershipMapper;
import janus.tenancy.organization.application.port.out.OrganizationMembershipRepository;
import janus.tenancy.organization.application.port.out.OrganizationRepository;
import janus.tenancy.organization.application.port.usecase.OrganizationMembershipUseCase;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembership;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembershipCreateInput;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembershipOutput;
import janus.tenancy.organization.application.port.usecase.model.OrganizationMembershipUpdateInput;
import janus.tenancy.organization.domain.type.OrganizationRole;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@PreAuthorize("isAuthenticated()")
public class OrganizationMembershipService implements OrganizationMembershipUseCase {

    private static final String ORGANIZATION = "Organization";
    private static final String ORGANIZATION_MEMBERSHIP = "Organization membership";
    private static final int MAX_QUERY_LENGTH = 320;

    private final OrganizationMembershipRepository repository;
    private final OrganizationRepository organizationRepository;
    private final OrganizationAccess organizationAccess;
    private final OrganizationMembershipMapper mapper;
    private final MemberAccountDirectory accounts;

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'ORGANIZATIONS_WRITE')")
    @Transactional
    public OrganizationMembershipOutput createOrganizationMembership(UUID organizationId, OrganizationMembershipCreateInput input) {
        validateOrganizationId(organizationId);
        validateCreateInput(input);
        lockOrganization(organizationId);
        organizationAccess.requireOwner(organizationId);

        if (repository.existsByOrganizationIdAndUserId(organizationId, input.userId())) {
            throw new ResourceAlreadyExistsException(ORGANIZATION_MEMBERSHIP, "userId", input.userId());
        }

        var account = accounts.findAccounts(Set.of(input.userId())).get(input.userId());
        if (account == null || !account.active()) {
            throw new InvalidRequestException("An organization member must have an active dashboard account");
        }

        var membership = mapper.toOrganizationMembership(organizationId, input);
        var savedMembership = repository.save(membership);

        return mapper.toOutput(savedMembership, account);
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'ORGANIZATIONS_READ') and "
            + "@organizationAccess.canReadMembership(#membershipId, authentication)")
    @Transactional(readOnly = true)
    public OrganizationMembershipOutput getOrganizationMembership(UUID membershipId) {
        var membership = findOrganizationMembership(membershipId);

        return mapper.toOutput(membership, findAccount(membership.getUserId()));
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'ORGANIZATIONS_READ') and "
            + "@organizationAccess.canRead(#organizationId, authentication)")
    @Transactional(readOnly = true)
    public List<OrganizationMembershipOutput> getOrganizationMemberships(UUID organizationId, String query) {
        validateOrganizationId(organizationId);
        var normalized = SearchUtils.normalizeQuery(query);

        var memberships = repository.findAllByOrganizationId(organizationId);
        if (memberships.isEmpty()) {
            return List.of();
        }
        var userIds = memberships.stream().map(OrganizationMembership::getUserId).collect(Collectors.toSet());
        var profiles = accounts.findAccounts(userIds);
        return memberships.stream()
                .map(membership -> mapper.toOutput(membership, requireAccount(profiles, membership.getUserId())))
                .filter(membership -> SearchUtils.matches(normalized, membership.displayName(), membership.email()))
                .toList();
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'ORGANIZATIONS_READ') and "
            + "@organizationAccess.isOwner(#organizationId, authentication)")
    @Transactional(readOnly = true)
    public List<MemberAccount> getMemberCandidates(UUID organizationId, String query) {
        validateOrganizationId(organizationId);
        if (query == null || query.isBlank()) {
            return List.of();
        }
        var normalized = query.strip();
        if (normalized.length() > MAX_QUERY_LENGTH) {
            throw new InvalidRequestException("Account search must not exceed " + MAX_QUERY_LENGTH + " characters");
        }
        var existing = repository.findUserIdsByOrganizationId(organizationId);
        return accounts.searchAccountsExcluding(existing, normalized);
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'ORGANIZATIONS_WRITE')")
    @Transactional
    public OrganizationMembershipOutput updateOrganizationMembership(UUID membershipId, OrganizationMembershipUpdateInput input) {
        validateUpdateInput(input);

        var organizationId = findOrganizationId(membershipId);
        lockOrganization(organizationId);
        organizationAccess.requireOwner(organizationId);
        var membership = findOrganizationMembership(membershipId);
        if (input.role() != OrganizationRole.OWNER) {
            ensureOwnerRemains(membership);
        }
        var account = findAccount(membership.getUserId());
        var updatedMembership = mapper.toUpdatedOrganizationMembership(membership, input);
        var savedMembership = repository.save(updatedMembership);

        return mapper.toOutput(savedMembership, account);
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'ORGANIZATIONS_WRITE')")
    @Transactional
    public void deleteOrganizationMembership(UUID membershipId) {
        var organizationId = findOrganizationId(membershipId);
        lockOrganization(organizationId);
        organizationAccess.requireOwner(organizationId);
        var membership = findOrganizationMembership(membershipId);
        ensureOwnerRemains(membership);
        repository.deleteById(membershipId);
    }

    private OrganizationMembership findOrganizationMembership(UUID membershipId) {
        return repository.findById(membershipId)
                .orElseThrow(() -> new ResourceNotFoundException(ORGANIZATION_MEMBERSHIP, "id", membershipId));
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

    private UUID findOrganizationId(UUID membershipId) {
        return repository.findOrganizationIdById(membershipId)
                .orElseThrow(() -> new ResourceNotFoundException(ORGANIZATION_MEMBERSHIP, "id", membershipId));
    }

    private void lockOrganization(UUID organizationId) {
        // All membership changes share this lock before checking roles or counting owners.
        organizationRepository.findByIdForUpdate(organizationId)
                .orElseThrow(() -> new ResourceNotFoundException(ORGANIZATION, "id", organizationId));
    }

    private void ensureOwnerRemains(OrganizationMembership membership) {
        if (membership.getRole() == OrganizationRole.OWNER
                && repository.countByOrganizationIdAndRole(membership.getOrganizationId(), OrganizationRole.OWNER) <= 1) {
            throw new ForbiddenException("The last organization owner cannot be removed or demoted");
        }
    }

    private void validateOrganizationId(UUID organizationId) {
        if (organizationId == null) {
            throw new InvalidRequestException("Organization id must not be null");
        }
    }

    private void validateCreateInput(OrganizationMembershipCreateInput input) {
        if (input == null) {
            throw new InvalidRequestException("Organization membership input must not be null");
        }

        if (input.userId() == null) {
            throw new InvalidRequestException("Organization membership user id must not be null");
        }

        validateRole(input.role());
    }

    private void validateUpdateInput(OrganizationMembershipUpdateInput input) {
        if (input == null) {
            throw new InvalidRequestException("Organization membership update input must not be null");
        }

        validateRole(input.role());
    }

    private void validateRole(OrganizationRole role) {
        if (role == null) {
            throw new InvalidRequestException("Organization membership role must not be null");
        }
    }
}
