package janus.tenancy.organization.application.port.out;

import janus.tenancy.organization.application.port.usecase.model.OrganizationMembership;
import janus.tenancy.organization.domain.type.OrganizationRole;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface OrganizationMembershipRepository {

    OrganizationMembership save(OrganizationMembership membership);
    Optional<OrganizationMembership> findById(UUID id);
    Optional<OrganizationMembership> findByOrganizationIdAndUserId(UUID organizationId, UUID userId);
    Optional<UUID> findOrganizationIdById(UUID id);
    long countByOrganizationIdAndRole(UUID organizationId, OrganizationRole role);
    List<OrganizationMembership> findAllByOrganizationId(UUID organizationId);
    Set<UUID> findUserIdsByOrganizationId(UUID organizationId);
    boolean existsByOrganizationIdAndUserId(UUID organizationId, UUID userId);
    void deleteById(UUID id);
}
