package janus.auth.oauth2.token.application.port.out;

import janus.auth.oauth2.token.application.port.usecase.model.RefreshToken;
import janus.auth.oauth2.token.application.port.usecase.model.RefreshTokenGrant;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface RefreshTokenRepository {

    UUID createFamily(RefreshTokenGrant grant);
    void saveToken(UUID familyId, String tokenHash, Instant expiresAt);

    /**
     * Locks the family before reading the token so rotation and revocation cannot
     * race across different tokens in the same family. Includes consumed tokens
     * so the caller can detect reuse.
     */
    Optional<RefreshToken> findByTokenHashForUpdate(String tokenHash);

    boolean markConsumed(String tokenHash, Instant now);
    void revokeFamily(UUID familyId, Instant now);

    /**
     * Removes bounded batches of tokens from expired families, then empty families.
     * Keeps consumed tokens in unexpired families for reuse detection.
     */
    void deleteExpiredFamilies(Instant cutoff, int batchSize);
}
