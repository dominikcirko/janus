package janus.auth.oauth2.token.adapter.out.persistence;

import janus.auth.oauth2.token.adapter.out.persistence.entity.RefreshTokenEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JpaRefreshTokenRepository extends JpaRepository<RefreshTokenEntity, UUID> {

    Optional<RefreshTokenEntity> findByTokenHashAndTenantId(String tokenHash, UUID tenantId);

    @Query("""
            select token.id
            from RefreshTokenEntity token
            where token.tenantId = :tenantId
              and token.family.tenantId = :tenantId
              and token.family.expiresAt <= :cutoff
              and token.family.id in :familyIds
            order by token.family.id, token.id
            """)
    List<UUID> findExpiredFamilyTokenIds(@Param("tenantId") UUID tenantId, @Param("cutoff") Instant cutoff,
                                       @Param("familyIds") List<UUID> familyIds, Pageable pageable);

    @Modifying
    @Query("""
            delete from RefreshTokenEntity token
            where token.tenantId = :tenantId
              and token.id in :ids
              and token.family.id in (
                  select family.id from RefreshTokenFamilyEntity family
                  where family.tenantId = :tenantId and family.expiresAt <= :cutoff
              )
            """)
    int deleteExpiredFamilyTokens(@Param("tenantId") UUID tenantId, @Param("cutoff") Instant cutoff,
                                 @Param("ids") List<UUID> ids);
}
