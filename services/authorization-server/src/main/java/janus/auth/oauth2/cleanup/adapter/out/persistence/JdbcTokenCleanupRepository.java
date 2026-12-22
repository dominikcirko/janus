package janus.auth.oauth2.cleanup.adapter.out.persistence;

import janus.auth.oauth2.cleanup.application.port.out.TokenCleanupRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

/**
 * Uses JDBC because cleanup runs across tenants without selecting one.
 * Opening a Hibernate session would call our resolver and fail without a tenant,
 * so this repository uses its own JDBC transaction as well.
 */
@Repository
public class JdbcTokenCleanupRepository implements TokenCleanupRepository {

    private static final String CUTOFF_PARAMETER = "cutoff";
    private static final String BATCH_SIZE_PARAMETER = "batchSize";

    private static final String DELETE_EXPIRED_CODES = """
            WITH expired_codes AS (
                SELECT id
                FROM authorization_code
                WHERE expires_at <= :cutoff
                ORDER BY expires_at, id
                LIMIT :batchSize
                FOR UPDATE SKIP LOCKED
            )
            DELETE FROM authorization_code
            WHERE id IN (SELECT id FROM expired_codes)
            """;

    private static final String LOCK_EXPIRED_FAMILIES = """
            SELECT id
            FROM refresh_token_family
            WHERE expires_at <= :cutoff
            ORDER BY expires_at, id
            LIMIT :batchSize
            FOR UPDATE SKIP LOCKED
            """;

    private static final String DELETE_FAMILY_TOKENS = """
            WITH family_tokens AS (
                SELECT id
                FROM refresh_token
                WHERE family_id IN (:familyIds)
                ORDER BY family_id, id
                LIMIT :batchSize
                FOR UPDATE SKIP LOCKED
            )
            DELETE FROM refresh_token
            WHERE id IN (SELECT id FROM family_tokens)
            """;

    private static final String DELETE_EMPTY_FAMILIES = """
            DELETE FROM refresh_token_family family
            WHERE family.id IN (:familyIds)
              AND family.expires_at <= :cutoff
              AND NOT EXISTS (
                  SELECT 1 FROM refresh_token token
                  WHERE token.family_id = family.id
              )
            """;

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;

    public JdbcTokenCleanupRepository(DataSource dataSource) {
        jdbc = JdbcClient.create(dataSource);
        transaction = new TransactionTemplate(new JdbcTransactionManager(dataSource));
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public void deleteExpired(Instant cutoff, int batchSize) {
        var cutoffTime = Timestamp.from(cutoff);
        transaction.executeWithoutResult(_ -> {
            jdbc.sql(DELETE_EXPIRED_CODES)
                    .param(CUTOFF_PARAMETER, cutoffTime)
                    .param(BATCH_SIZE_PARAMETER, batchSize)
                    .update();

            var familyIds = jdbc.sql(LOCK_EXPIRED_FAMILIES)
                    .param(CUTOFF_PARAMETER, cutoffTime)
                    .param(BATCH_SIZE_PARAMETER, batchSize)
                    .query(UUID.class)
                    .list();
            if (familyIds.isEmpty()) {
                return;
            }

            jdbc.sql(DELETE_FAMILY_TOKENS)
                    .param("familyIds", familyIds)
                    .param(BATCH_SIZE_PARAMETER, batchSize)
                    .update();
            jdbc.sql(DELETE_EMPTY_FAMILIES)
                    .param("familyIds", familyIds)
                    .param(CUTOFF_PARAMETER, cutoffTime)
                    .update();
        });
    }
}
