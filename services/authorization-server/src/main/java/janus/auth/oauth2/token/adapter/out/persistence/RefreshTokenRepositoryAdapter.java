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
import org.springframework.data.domain.PageRequest;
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
    public boolean markConsumed(String tokenHash, Instant now) {
        var token = tokenRepo.findByTokenHashAndTenantId(tokenHash, TenantContext.currentTenantId());
        if (token.isEmpty()) {
            return false;
        }
        token.get().consume(now);
        return true;
    }

    @Override
    public void revokeFamily(UUID familyId, Instant now) {
        familyRepo.findByIdAndTenantId(familyId, TenantContext.currentTenantId())
                .ifPresent(family -> family.revoke(now));
    }

    @Override
    public void deleteExpiredFamilies(Instant cutoff, int batchSize) {
        var tenantId = TenantContext.currentTenantId();
        var page = PageRequest.of(0, batchSize);
        var families = familyRepo.findExpiredForUpdate(tenantId, cutoff, page);
        if (families.isEmpty()) {
            return;
        }
        var familyIds = families.stream().map(RefreshTokenFamilyEntity::getId).toList();
        var tokenIds = tokenRepo.findExpiredFamilyTokenIds(tenantId, cutoff, familyIds, page);
        if (!tokenIds.isEmpty()) {
            tokenRepo.deleteExpiredFamilyTokens(tenantId, cutoff, tokenIds);
        }
        // A large family may need several batches before its last token is removed.
        familyRepo.deleteExpiredEmptyFamilies(tenantId, cutoff, familyIds);
    }
}
