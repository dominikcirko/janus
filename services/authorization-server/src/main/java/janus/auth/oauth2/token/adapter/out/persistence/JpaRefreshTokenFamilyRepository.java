package janus.auth.oauth2.token.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import janus.auth.oauth2.token.adapter.out.persistence.entity.RefreshTokenFamilyEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JpaRefreshTokenFamilyRepository extends JpaRepository<RefreshTokenFamilyEntity, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select family
            from RefreshTokenFamilyEntity family
            where family.tenantId = :tenantId
              and exists (
                  select token.id
                  from RefreshTokenEntity token
                  where token.family = family
                    and token.tenantId = :tenantId
                    and token.tokenHash = :tokenHash
              )
            """)
    Optional<RefreshTokenFamilyEntity> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash,
                                                              @Param("tenantId") UUID tenantId);

    Optional<RefreshTokenFamilyEntity> findByIdAndTenantId(UUID id, UUID tenantId);

    /**
     * Skips families locked by rotation, revocation or another cleanup worker.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("""
            select family
            from RefreshTokenFamilyEntity family
            where family.tenantId = :tenantId and family.expiresAt <= :cutoff
            order by family.expiresAt, family.id
            """)
    List<RefreshTokenFamilyEntity> findExpiredForUpdate(@Param("tenantId") UUID tenantId,
                                                      @Param("cutoff") Instant cutoff, Pageable pageable);

    @Modifying
    @Query("""
            delete from RefreshTokenFamilyEntity family
            where family.tenantId = :tenantId
              and family.expiresAt <= :cutoff
              and family.id in :ids
              and not exists (
                  select token.id from RefreshTokenEntity token
                  where token.family = family and token.tenantId = :tenantId
              )
            """)
    int deleteExpiredEmptyFamilies(@Param("tenantId") UUID tenantId, @Param("cutoff") Instant cutoff,
                                  @Param("ids") List<UUID> ids);
}
