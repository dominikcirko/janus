package janus.tenancy.tenant.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import janus.tenancy.tenant.adapter.out.persistence.entity.TenantEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JpaTenantRepository extends JpaRepository<TenantEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select tenant from TenantEntity tenant where tenant.id = :id")
    Optional<TenantEntity> findByIdForUpdate(@Param("id") UUID id);

    List<TenantEntity> findAllByOrganizationId(UUID organizationId);
    boolean existsByOrganizationIdAndSlug(UUID organizationId, String slug);
    boolean existsByIssuer(String issuer);

    @Query("select tenant.issuer from TenantEntity tenant where tenant.id = :id")
    Optional<String> findIssuerById(@Param("id") UUID id);

    @Query("select tenant.organization.id from TenantEntity tenant where tenant.id = :id")
    Optional<UUID> findOrganizationIdById(@Param("id") UUID id);
}
