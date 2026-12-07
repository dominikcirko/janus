package janus.auth.oauth2.cleanup.application.port.usecase;

import java.time.Instant;

public interface TokenCleanupUseCase {
    void cleanup(Instant cutoff, int batchSize);
}
