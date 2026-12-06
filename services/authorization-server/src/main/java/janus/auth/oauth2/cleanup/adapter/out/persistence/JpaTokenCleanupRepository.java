package janus.auth.oauth2.cleanup.adapter.out.persistence;

import janus.auth.oauth2.authorization.adapter.out.persistence.entity.AuthorizationCodeEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface JpaTokenCleanupRepository extends Repository<AuthorizationCodeEntity, UUID> {

    /**
     * selects tenant IDs from both tables so cleanup covers expired codes and refresh families in a single query
     */
    @Query("""
            select expired.tenantId
            from (
                select code.tenantId as tenantId, code.expiresAt as expiresAt
                from AuthorizationCodeEntity code
                where code.expiresAt <= :cutoff
                union all
                select family.tenantId as tenantId, family.expiresAt as expiresAt
                from RefreshTokenFamilyEntity family
                where family.expiresAt <= :cutoff
            ) expired
            group by expired.tenantId
            order by min(expired.expiresAt), expired.tenantId
            """)
    List<UUID> findTenantIdsWithExpiredData(@Param("cutoff") Instant cutoff, Pageable pageable);
}
