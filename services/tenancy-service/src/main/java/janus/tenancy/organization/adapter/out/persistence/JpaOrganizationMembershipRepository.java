package janus.tenancy.organization.adapter.out.persistence;

import janus.tenancy.organization.adapter.out.persistence.entity.OrganizationMembershipEntity;
import janus.tenancy.organization.domain.type.OrganizationRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface JpaOrganizationMembershipRepository extends JpaRepository<OrganizationMembershipEntity, UUID> {

    Optional<OrganizationMembershipEntity> findByOrganizationIdAndUserId(UUID organizationId, UUID userId);

    @Query("select membership.organization.id from OrganizationMembershipEntity membership where membership.id = :id")
    Optional<UUID> findOrganizationIdById(@Param("id") UUID id);

    long countByOrganizationIdAndRole(UUID organizationId, OrganizationRole role);

    List<OrganizationMembershipEntity> findAllByOrganizationId(UUID organizationId);

    @Query("select membership.userId from OrganizationMembershipEntity membership where membership.organization.id = :organizationId")
    Set<UUID> findUserIdsByOrganizationId(@Param("organizationId") UUID organizationId);

    boolean existsByOrganizationIdAndUserId(UUID organizationId, UUID userId);
}
