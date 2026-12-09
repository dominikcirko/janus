package janus.auth.oauth2.cleanup.adapter.out.persistence;

import janus.auth.oauth2.cleanup.application.port.out.TokenCleanupRepository;
import janus.auth.oauth2.testhelper.OAuthPersistenceTestSupport;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static janus.auth.oauth2.testdata.OAuthPersistenceTestDataFactory.SCOPES;
import static janus.auth.oauth2.testdata.OAuthPersistenceTestDataFactory.createCode;
import static janus.auth.oauth2.testdata.OAuthPersistenceTestDataFactory.createRefreshGrant;
import static janus.auth.oauth2.testdata.OAuthPersistenceTestDataFactory.newHash;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class JdbcTokenCleanupRepositoryIntegrationTest extends OAuthPersistenceTestSupport {

    private static final List<Instant> EXPIRED_TIMES = List.of(EXPIRED_AT, NOW);
    private static final int BATCH_SIZE = 2;
    private static final int RECORDS_OVER_BATCH = 3;
    private static final int NO_TOKENS = 0;
    private static final int ONE_TOKEN = 1;
    private static final int ONE_REMAINING = 1;
    private static final int CODES_AFTER_FIRST_PASS = 2;
    private static final int LARGE_BATCH_SIZE = 10;
    private static final String CODE_IDS_QUERY = "SELECT id FROM authorization_code";
    private static final String FAMILY_IDS_QUERY = "SELECT id FROM refresh_token_family";
    private static final String TOKEN_COUNT_QUERY = "SELECT count(*) FROM refresh_token WHERE family_id = :familyId";
    private static final String FAMILY_ID_PARAMETER = "familyId";
    private static final String CREATE_FAILURE_FUNCTION = """
            CREATE FUNCTION fail_test_token_delete() RETURNS trigger LANGUAGE plpgsql AS $$
            BEGIN
                RAISE EXCEPTION 'Test token deletion failure';
            END;
            $$
            """;
    private static final String CREATE_FAILURE_TRIGGER = """
            CREATE TRIGGER fail_test_token_delete BEFORE DELETE ON refresh_token
            FOR EACH ROW EXECUTE FUNCTION fail_test_token_delete()
            """;
    private static final String DROP_FAILURE_TRIGGER = "DROP TRIGGER IF EXISTS fail_test_token_delete ON refresh_token";
    private static final String DROP_FAILURE_FUNCTION = "DROP FUNCTION IF EXISTS fail_test_token_delete()";

    @Autowired
    private TokenCleanupRepository cleanup;

    @Test
    void testWhenCodesExpireAcrossTenants_thenDeleteThroughCutoffAndKeepFutureCodes() {
        saveCode(TENANT_ID, EXPIRED_AT);
        saveCode(OTHER_TENANT_ID, EXPIRED_AT);
        saveCode(OTHER_TENANT_ID, NOW);
        var firstValid = saveCode(TENANT_ID, VALID_UNTIL);
        var secondValid = saveCode(OTHER_TENANT_ID, VALID_UNTIL);

        cleanup.deleteExpired(NOW, LARGE_BATCH_SIZE);

        var remainingIds = jdbc.sql(CODE_IDS_QUERY).query(UUID.class).list();
        assertEquals(Set.of(firstValid, secondValid), Set.copyOf(remainingIds));
    }

    @Test
    void testWhenFamilyExpires_thenDeleteItsTokensAndRetainActiveFamilyReuseHistory() {
        var expiredFamily = saveFamily(TENANT_ID, EXPIRED_AT, VALID_UNTIL, ONE_TOKEN);
        var activeFamily = saveFamily(OTHER_TENANT_ID, VALID_UNTIL, EXPIRED_AT, ONE_TOKEN);

        cleanup.deleteExpired(NOW, LARGE_BATCH_SIZE);

        assertEquals(List.of(activeFamily), jdbc.sql(FAMILY_IDS_QUERY).query(UUID.class).list());
        assertEquals(NO_TOKENS, tokenCount(expiredFamily));
        assertEquals(ONE_TOKEN, tokenCount(activeFamily));
    }

    @ParameterizedTest
    @FieldSource("EXPIRED_TIMES")
    void testWhenExpiredFamilyHasNoTokens_thenDeleteIt(Instant expiresAt) {
        saveFamily(TENANT_ID, expiresAt, expiresAt, NO_TOKENS);

        cleanup.deleteExpired(NOW, BATCH_SIZE);

        assertTrue(jdbc.sql(FAMILY_IDS_QUERY).query(UUID.class).list().isEmpty());
    }

    @Test
    void testWhenExpiredCodesExceedBatch_thenDeleteInBoundedPasses() {
        for (int index = NO_TOKENS; index < RECORDS_OVER_BATCH; index++) {
            saveCode(TENANT_ID, EXPIRED_AT);
        }
        var validCode = saveCode(OTHER_TENANT_ID, VALID_UNTIL);

        cleanup.deleteExpired(NOW, BATCH_SIZE);

        var remainingIds = jdbc.sql(CODE_IDS_QUERY).query(UUID.class).list();
        assertEquals(CODES_AFTER_FIRST_PASS, remainingIds.size());
        assertTrue(remainingIds.contains(validCode));

        cleanup.deleteExpired(NOW, BATCH_SIZE);

        assertEquals(List.of(validCode), jdbc.sql(CODE_IDS_QUERY).query(UUID.class).list());
    }

    @Test
    void testWhenFamilyTokensExceedBatch_thenRetainFamilyUntilLastTokenDeleted() {
        var familyId = saveFamily(TENANT_ID, EXPIRED_AT, EXPIRED_AT, RECORDS_OVER_BATCH);

        cleanup.deleteExpired(NOW, BATCH_SIZE);

        assertEquals(ONE_REMAINING, tokenCount(familyId));
        assertEquals(List.of(familyId), jdbc.sql(FAMILY_IDS_QUERY).query(UUID.class).list());

        cleanup.deleteExpired(NOW, BATCH_SIZE);

        assertEquals(NO_TOKENS, tokenCount(familyId));
        assertTrue(jdbc.sql(FAMILY_IDS_QUERY).query(UUID.class).list().isEmpty());
    }

    @Test
    void testWhenExpiredFamiliesExceedBatch_thenDeleteInBoundedPasses() {
        for (int index = NO_TOKENS; index < RECORDS_OVER_BATCH; index++) {
            saveFamily(TENANT_ID, EXPIRED_AT, EXPIRED_AT, NO_TOKENS);
        }

        cleanup.deleteExpired(NOW, BATCH_SIZE);

        assertEquals(ONE_REMAINING, jdbc.sql(FAMILY_IDS_QUERY).query(UUID.class).list().size());

        cleanup.deleteExpired(NOW, BATCH_SIZE);

        assertTrue(jdbc.sql(FAMILY_IDS_QUERY).query(UUID.class).list().isEmpty());
    }

    @Test
    void testWhenTokenDeletionFails_thenRollBackEarlierCodeDeletion() {
        var codeId = saveCode(TENANT_ID, EXPIRED_AT);
        var familyId = saveFamily(OTHER_TENANT_ID, EXPIRED_AT, EXPIRED_AT, ONE_TOKEN);
        jdbc.sql(CREATE_FAILURE_FUNCTION).update();
        try {
            jdbc.sql(CREATE_FAILURE_TRIGGER).update();

            assertThrows(DataAccessException.class, () -> cleanup.deleteExpired(NOW, BATCH_SIZE));

            assertEquals(List.of(codeId), jdbc.sql(CODE_IDS_QUERY).query(UUID.class).list());
            assertEquals(List.of(familyId), jdbc.sql(FAMILY_IDS_QUERY).query(UUID.class).list());
            assertEquals(ONE_TOKEN, tokenCount(familyId));
        } finally {
            jdbc.sql(DROP_FAILURE_TRIGGER).update();
            jdbc.sql(DROP_FAILURE_FUNCTION).update();
        }

        cleanup.deleteExpired(NOW, BATCH_SIZE);

        assertTrue(jdbc.sql(CODE_IDS_QUERY).query(UUID.class).list().isEmpty());
        assertFalse(jdbc.sql(FAMILY_IDS_QUERY).query(UUID.class).list().contains(familyId));
        assertEquals(NO_TOKENS, tokenCount(familyId));
    }

    private UUID saveCode(UUID tenantId, Instant expiresAt) {
        return inTenant(tenantId, () -> {
            var grant = createCode(UUID.randomUUID(), newHash(), SCOPES, expiresAt);
            codes.save(grant);
            return grant.attemptId();
        });
    }

    private UUID saveFamily(UUID tenantId, Instant expiresAt, Instant tokenExpiresAt, int tokenCount) {
        return inTenant(tenantId, () -> {
            var familyId = tokens.createFamily(createRefreshGrant(SCOPES, expiresAt));
            for (int index = NO_TOKENS; index < tokenCount; index++) {
                tokens.saveToken(familyId, newHash(), tokenExpiresAt);
            }
            return familyId;
        });
    }

    private int tokenCount(UUID familyId) {
        return jdbc.sql(TOKEN_COUNT_QUERY).param(FAMILY_ID_PARAMETER, familyId).query(Integer.class).single();
    }
}
