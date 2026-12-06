package janus.auth.oauth2.authorization.adapter.out.persistence;

import jakarta.persistence.EntityManager;
import janus.common.TenantContext;
import janus.auth.oauth2.authorization.adapter.out.persistence.mapper.AuthorizationCodePersistenceMapper;
import janus.auth.oauth2.authorization.adapter.out.persistence.entity.AuthorizationCodeEntity;
import janus.auth.oauth2.authorization.application.port.out.AuthorizationCodeRepository;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationCodeGrant;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.time.Instant;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class AuthorizationCodeRepositoryAdapter implements AuthorizationCodeRepository {

    private static final int VALID_CODE_CONSUMED_COUNT = 1;

    private final EntityManager entityManager;
    private final JpaAuthorizationCodeRepository repo;
    private final AuthorizationCodePersistenceMapper mapper;

    @Override
    @Transactional(readOnly = true)
    public Optional<AuthorizationCodeGrant> findByCodeHash(String codeHash) {
        return repo.findByCodeHashAndTenantIdAndConsumedAtIsNull(codeHash, TenantContext.currentTenantId())
                .map(mapper::toGrant);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean markConsumedIfValid(String codeHash, Instant now) {
        int consumedCodeCount = repo.markConsumedIfValid(codeHash, TenantContext.currentTenantId(), now);
        return consumedCodeCount == VALID_CODE_CONSUMED_COUNT;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteExpired(Instant cutoff, int batchSize) {
        var tenantId = TenantContext.currentTenantId();
        var ids = repo.findExpiredIds(tenantId, cutoff, PageRequest.of(0, batchSize));
        if (!ids.isEmpty()) {
            repo.deleteExpiredByIds(tenantId, cutoff, ids);
        }
    }

    @Override
    @Transactional
    public void save(AuthorizationCodeGrant grant) {
        var entity = AuthorizationCodeEntity.builder()
                .id(grant.attemptId())
                .codeHash(grant.codeHash())
                .userId(grant.userId())
                .clientId(grant.clientId())
                .redirectUri(grant.redirectUri().toString())
                .scope(String.join(" ", grant.scopes()))
                .codeChallenge(grant.codeChallenge())
                .codeChallengeMethod(grant.codeChallengeMethod())
                .expiresAt(grant.expiresAt())
                .build();

        // The attempt ID is already set, so persist explicitly requests an insert.
        // The primary key rejects a second code for the same attempt.
        entityManager.persist(entity);
    }
}
