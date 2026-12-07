package janus.auth.oauth2.cleanup.application.port.out;

import java.time.Instant;

public interface TokenCleanupRepository {
    void deleteExpired(Instant cutoff, int batchSize);
}
