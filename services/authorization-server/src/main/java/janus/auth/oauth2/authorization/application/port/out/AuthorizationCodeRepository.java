package janus.auth.oauth2.authorization.application.port.out;

import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationCodeGrant;

import java.time.Instant;
import java.util.Optional;

public interface AuthorizationCodeRepository {

    void save(AuthorizationCodeGrant grant);
    Optional<AuthorizationCodeGrant> findByCodeHash(String codeHash);
    boolean markConsumedIfValid(String codeHash, Instant now);
    void deleteExpired(Instant cutoff, int batchSize);
}
