package janus.common.messaging.outbox;

import java.util.UUID;

public record OutboxClaim(OutboxMessage message, UUID claimId, long failedAttempts) {
}
