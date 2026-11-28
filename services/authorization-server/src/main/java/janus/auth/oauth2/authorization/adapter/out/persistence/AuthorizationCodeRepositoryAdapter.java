package janus.auth.oauth2.authorization.adapter.out.persistence;

import jakarta.persistence.EntityManager;
import janus.auth.oauth2.authorization.adapter.out.persistence.entity.AuthorizationCodeEntity;
import janus.auth.oauth2.authorization.application.port.out.AuthorizationCodeRepository;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationCodeGrant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
public class AuthorizationCodeRepositoryAdapter implements AuthorizationCodeRepository {

    private final EntityManager entityManager;

    @Override
    @Transactional
    public void save(AuthorizationCodeGrant grant) {
        var entity = AuthorizationCodeEntity.builder()
                .attemptId(grant.attemptId())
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
