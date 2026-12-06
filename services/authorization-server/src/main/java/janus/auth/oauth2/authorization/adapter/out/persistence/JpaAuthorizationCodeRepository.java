package janus.auth.oauth2.authorization.adapter.out.persistence;

import janus.auth.oauth2.authorization.adapter.out.persistence.entity.AuthorizationCodeEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JpaAuthorizationCodeRepository extends JpaRepository<AuthorizationCodeEntity, UUID> {

    Optional<AuthorizationCodeEntity> findByCodeHashAndTenantIdAndConsumedAtIsNull(String codeHash, UUID tenantId);

    @Modifying
    @Query("""
            update AuthorizationCodeEntity code
            set code.consumedAt = :now
            where code.codeHash = :codeHash
              and code.tenantId = :tenantId
              and code.consumedAt is null
              and code.expiresAt > :now
            """)
    int markConsumedIfValid(@Param("codeHash") String codeHash,
                            @Param("tenantId") UUID tenantId,
                            @Param("now") Instant now);

    @Query("""
            select code.id
            from AuthorizationCodeEntity code
            where code.tenantId = :tenantId and code.expiresAt <= :cutoff
            order by code.expiresAt, code.id
            """)
    List<UUID> findExpiredIds(@Param("tenantId") UUID tenantId, @Param("cutoff") Instant cutoff, Pageable pageable);

    @Modifying
    @Query("""
            delete from AuthorizationCodeEntity code
            where code.tenantId = :tenantId
              and code.expiresAt <= :cutoff
              and code.id in :ids
            """)
    int deleteExpiredByIds(@Param("tenantId") UUID tenantId, @Param("cutoff") Instant cutoff,
                           @Param("ids") List<UUID> ids);
}
