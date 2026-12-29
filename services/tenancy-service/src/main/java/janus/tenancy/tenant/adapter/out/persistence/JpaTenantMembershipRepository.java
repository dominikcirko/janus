package janus.tenancy.tenant.adapter.out.persistence;

import janus.tenancy.tenant.adapter.out.persistence.entity.TenantMembershipEntity;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import janus.tenancy.tenant.domain.type.TenantStatus;
import janus.tenancy.organization.domain.type.OrganizationStatus;
import janus.common.tenancy.TenantRole;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JpaTenantMembershipRepository extends JpaRepository<TenantMembershipEntity, UUID> {

    @Query("select membership.tenant.id from TenantMembershipEntity membership where membership.id = :id")
    Optional<UUID> findTenantIdById(@Param("id") UUID id);

    long countByTenantIdAndRoleAndStatus(UUID tenantId, TenantRole role, TenantMembershipStatus status);

    Optional<TenantMembershipEntity> findByTenantIdAndUserId(UUID tenantId, UUID userId);
    List<TenantMembershipEntity> findAllByTenantId(UUID tenantId);

    @Query("""
            select membership from TenantMembershipEntity membership
            join fetch membership.tenant tenant
            join fetch tenant.organization organization
            where membership.userId = :userId and membership.status = :membershipStatus
                and tenant.status = :tenantStatus and organization.status = :organizationStatus
            order by lower(organization.name), lower(tenant.name), tenant.id
            """)
    List<TenantMembershipEntity> findAccessibleByUserId(@Param("userId") UUID userId,
            @Param("membershipStatus") TenantMembershipStatus membershipStatus,
            @Param("tenantStatus") TenantStatus tenantStatus,
            @Param("organizationStatus") OrganizationStatus organizationStatus);
    boolean existsByTenantIdAndUserId(UUID tenantId, UUID userId);
}
