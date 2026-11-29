package janus.auth.oauth2.token.adapter.out.persistence;

import jakarta.persistence.EntityManager;
import janus.auth.oauth2.token.adapter.out.persistence.entity.RefreshTokenEntity;
import janus.auth.oauth2.token.adapter.out.persistence.entity.RefreshTokenFamilyEntity;
import janus.auth.oauth2.token.adapter.out.persistence.mapper.RefreshTokenPersistenceMapper;
import janus.auth.oauth2.token.application.port.out.RefreshTokenRepository;
import janus.auth.oauth2.token.application.port.usecase.model.RefreshToken;
import janus.auth.oauth2.token.application.port.usecase.model.RefreshTokenGrant;
import janus.common.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class RefreshTokenRepositoryAdapter implements RefreshTokenRepository {

    private static final int VALID_TOKEN_CONSUMED_COUNT = 1;

    private final EntityManager entityManager;
    private final JpaRefreshTokenFamilyRepository familyRepo;
    private final JpaRefreshTokenRepository tokenRepo;
    private final RefreshTokenPersistenceMapper mapper;

    @Override
    public UUID createFamily(RefreshTokenGrant grant) {
        var entity = mapper.toFamily(grant);
        entityManager.persist(entity);
        return entity.getId();
    }

    @Override
    public void saveToken(UUID familyId, String tokenHash, Instant expiresAt) {
        var family = entityManager.getReference(RefreshTokenFamilyEntity.class, familyId);
        var entity = RefreshTokenEntity.builder()
                .family(family)
                .tokenHash(tokenHash)
                .expiresAt(expiresAt)
                .build();
        entityManager.persist(entity);
    }

    @Override
    public Optional<RefreshToken> findByTokenHashForUpdate(String tokenHash) {
        UUID tenantId = TenantContext.currentTenantId();
        if (familyRepo.findByTokenHashForUpdate(tokenHash, tenantId).isEmpty()) {
            return Optional.empty();
        }
        return tokenRepo.findByTokenHashAndTenantId(tokenHash, tenantId).map(mapper::toToken);
    }

    @Override
    public boolean markConsumedIfValid(String tokenHash, Instant now) {
        int consumedTokenCount = tokenRepo.markConsumedIfValid(tokenHash, TenantContext.currentTenantId(), now);
        return consumedTokenCount == VALID_TOKEN_CONSUMED_COUNT;
    }

    @Override
    public void revokeFamily(UUID familyId, Instant now) {
        familyRepo.findByIdAndTenantId(familyId, TenantContext.currentTenantId())
                .ifPresent(family -> family.revoke(now));
    }
}
