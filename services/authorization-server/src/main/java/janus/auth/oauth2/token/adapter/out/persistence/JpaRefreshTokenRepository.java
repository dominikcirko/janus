package janus.auth.oauth2.token.adapter.out.persistence;

import janus.auth.oauth2.token.adapter.out.persistence.entity.RefreshTokenEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface JpaRefreshTokenRepository extends JpaRepository<RefreshTokenEntity, UUID> {

    Optional<RefreshTokenEntity> findByTokenHashAndTenantId(String tokenHash, UUID tenantId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update RefreshTokenEntity token
            set token.consumedAt = :now,
                token.updatedAt = :now
            where token.tokenHash = :tokenHash
              and token.tenantId = :tenantId
              and token.consumedAt is null
              and token.expiresAt > :now
              and exists (
                  select family.id
                  from RefreshTokenFamilyEntity family
                  where family.id = token.family.id
                    and family.tenantId = :tenantId
                    and family.revokedAt is null
                    and family.expiresAt > :now
              )
            """)
    int markConsumedIfValid(@Param("tokenHash") String tokenHash,
                            @Param("tenantId") UUID tenantId,
                            @Param("now") Instant now);
}
