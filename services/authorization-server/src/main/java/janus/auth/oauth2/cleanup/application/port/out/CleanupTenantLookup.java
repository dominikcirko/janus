package janus.auth.oauth2.cleanup.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface CleanupTenantLookup {
    List<UUID> findTenantIdsWithExpiredData(Instant cutoff, int limit);
}
