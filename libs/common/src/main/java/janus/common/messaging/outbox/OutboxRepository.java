package janus.common.messaging.outbox;

import java.time.Duration;
import java.util.Optional;

public interface OutboxRepository {

    void saveForPublishing(OutboxMessage message);

    Optional<OutboxClaim> claim(Duration claimDuration);

    int deletePublished(OutboxClaim claim);

    int recordFailure(OutboxClaim claim, Duration delay, Throwable failure, boolean blocked);
}
