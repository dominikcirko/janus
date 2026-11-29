package janus.auth.oauth2.token.adapter.out.persistence;

import jakarta.persistence.LockModeType;
import janus.auth.oauth2.token.adapter.out.persistence.entity.RefreshTokenFamilyEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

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
}
