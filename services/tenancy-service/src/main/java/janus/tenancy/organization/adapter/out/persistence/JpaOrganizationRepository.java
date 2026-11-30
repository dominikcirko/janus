package janus.tenancy.organization.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import janus.tenancy.organization.adapter.out.persistence.entity.OrganizationEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JpaOrganizationRepository extends JpaRepository<OrganizationEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select organization from OrganizationEntity organization where organization.id = :id")
    Optional<OrganizationEntity> findByIdForUpdate(@Param("id") UUID id);

    @Query("""
            select organization from OrganizationEntity organization
            where exists (
                select membership.id from OrganizationMembershipEntity membership
                where membership.organization = organization and membership.userId = :userId
            )
            """)
    List<OrganizationEntity> findAllByMemberUserId(@Param("userId") UUID userId);

    boolean existsBySlug(String slug);
}
