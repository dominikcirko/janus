package janus.auth.oauth2.token.adapter.out.persistence;

import janus.auth.oauth2.token.adapter.out.persistence.entity.RefreshTokenEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface JpaRefreshTokenRepository extends JpaRepository<RefreshTokenEntity, UUID> {

    Optional<RefreshTokenEntity> findByTokenHashAndTenantId(String tokenHash, UUID tenantId);
}
