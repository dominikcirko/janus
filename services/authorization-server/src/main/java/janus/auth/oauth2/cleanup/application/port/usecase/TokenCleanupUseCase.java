package janus.auth.oauth2.cleanup.application.port.usecase;

import java.time.Instant;
import java.util.UUID;

public interface TokenCleanupUseCase {
    void cleanup(UUID tenantId, Instant cutoff, int batchSize);
}
