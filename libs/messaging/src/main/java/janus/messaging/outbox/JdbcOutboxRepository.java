package janus.messaging.outbox;

import janus.messaging.outbox.exception.OutboxPersistenceException;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;
import java.sql.Types;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

public final class JdbcOutboxRepository implements OutboxRepository {

    public static final String CLAIM_ID = "claimId";

    private static final String INSERT_MESSAGE = """
            INSERT INTO outbox_message (id, message_type, payload)
            VALUES (:id, :type, :payload)
            """;

    private static final String CLAIM_MESSAGE = """
            WITH next_message AS (
                SELECT id
                FROM outbox_message
                WHERE blocked = false AND available_at <= CURRENT_TIMESTAMP
                ORDER BY available_at, created_at, id
                LIMIT 1
                FOR UPDATE SKIP LOCKED
            )
            UPDATE outbox_message message
            SET claim_id = :claimId,
                available_at = CURRENT_TIMESTAMP + (:claimMillis * INTERVAL '1 millisecond')
            FROM next_message
            WHERE message.id = next_message.id
            RETURNING message.id, message.message_type, message.payload, message.failed_attempts
            """;

    private static final String DELETE_PUBLISHED_MESSAGE = """
            DELETE FROM outbox_message
            WHERE id = :id AND claim_id = :claimId
            """;

    private static final String RECORD_FAILURE = """
            UPDATE outbox_message
            SET failed_attempts = :failedAttempts,
                available_at = CURRENT_TIMESTAMP + (:delayMillis * INTERVAL '1 millisecond'),
                claim_id = NULL,
                last_error_type = :errorType,
                blocked = :blocked
            WHERE id = :id AND claim_id = :claimId
            """;

    private final JdbcClient jdbc;

    public JdbcOutboxRepository(DataSource dataSource) {
        jdbc = JdbcClient.create(dataSource);
    }

    @Override
    public void saveForPublishing(OutboxMessage message) {
        try {
            jdbc.sql(INSERT_MESSAGE)
                    .param("id", message.id())
                    .param("type", message.type())
                    .param("payload", message.payload(), Types.BINARY)
                    .update();
        } catch (DataAccessException ex) {
            throw new OutboxPersistenceException("Could not store outbox message " + message.id(), ex);
        }
    }

    @Override
    public Optional<OutboxClaim> claim(Duration claimDuration) {
        var claimId = UUID.randomUUID();
        return jdbc.sql(CLAIM_MESSAGE)
                .param(CLAIM_ID, claimId)
                .param("claimMillis", claimDuration.toMillis())
                .query((row, _) -> new OutboxClaim(
                        new OutboxMessage(row.getString("id"), row.getString("message_type"), row.getBytes("payload")),
                        claimId, row.getLong("failed_attempts")))
                .optional();
    }

    @Override
    public int deletePublished(OutboxClaim claimed) {
        return jdbc.sql(DELETE_PUBLISHED_MESSAGE)
                .param("id", claimed.message().id())
                .param(CLAIM_ID, claimed.claimId())
                .update();
    }

    @Override
    public int recordFailure(OutboxClaim claimed, Duration delay, Throwable failure, boolean blocked) {
        long failedAttempts = claimed.failedAttempts() == Long.MAX_VALUE
                ? Long.MAX_VALUE : claimed.failedAttempts() + 1;
        return jdbc.sql(RECORD_FAILURE)
                .param("id", claimed.message().id())
                .param(CLAIM_ID, claimed.claimId())
                .param("failedAttempts", failedAttempts)
                .param("delayMillis", delay.toMillis())
                .param("errorType", failure.getClass().getName())
                .param("blocked", blocked)
                .update();
    }
}
