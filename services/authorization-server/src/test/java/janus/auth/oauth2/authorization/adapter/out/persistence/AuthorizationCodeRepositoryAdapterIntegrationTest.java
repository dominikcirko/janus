package janus.auth.oauth2.authorization.adapter.out.persistence;

import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationCodeGrant;
import janus.auth.oauth2.testhelper.OAuthPersistenceTestSupport;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.IllegalTransactionStateException;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static janus.auth.oauth2.testdata.OAuthPersistenceTestDataFactory.SCOPES;
import static janus.auth.oauth2.testdata.OAuthPersistenceTestDataFactory.createCode;
import static janus.auth.oauth2.testdata.OAuthPersistenceTestDataFactory.newHash;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AuthorizationCodeRepositoryAdapterIntegrationTest extends OAuthPersistenceTestSupport {

    private static final List<Set<String>> SCOPE_SETS = List.of(SCOPES, Set.of());
    private static final List<Instant> EXPIRED_TIMES = List.of(EXPIRED_AT, NOW);
    private static final String TENANT_QUERY = "SELECT tenant_id FROM authorization_code WHERE id = :id";
    private static final String CONSUMED_QUERY = "SELECT consumed_at FROM authorization_code WHERE id = :id";
    private static final String ID_PARAMETER = "id";
    private static final String ROLLBACK_MESSAGE = "Token issuance failed";

    @ParameterizedTest
    @FieldSource("SCOPE_SETS")
    void testWhenCodeSaved_thenRoundTripGrantAndPersistCurrentTenant(Set<String> scopes) {
        var grant = createCode(UUID.randomUUID(), newHash(), scopes, VALID_UNTIL);
        save(grant);

        assertEquals(grant, inTenant(TENANT_ID, () -> codes.findByCodeHash(grant.codeHash()).orElseThrow()));
        assertEquals(TENANT_ID, jdbc.sql(TENANT_QUERY).param(ID_PARAMETER, grant.attemptId()).query(UUID.class).single());
    }

    @Test
    void testWhenValidCodeConsumed_thenConsumeOnceAndExcludeItFromLookup() {
        var grant = createCode(UUID.randomUUID(), newHash(), SCOPES, VALID_UNTIL);
        save(grant);

        assertTrue(inTenant(TENANT_ID, () -> codes.markConsumedIfValid(grant.codeHash(), NOW)));
        assertFalse(inTenant(TENANT_ID, () -> codes.markConsumedIfValid(grant.codeHash(), NOW)));
        assertTrue(inTenant(TENANT_ID, () -> codes.findByCodeHash(grant.codeHash())).isEmpty());
        assertEquals(NOW, jdbc.sql(CONSUMED_QUERY).param(ID_PARAMETER, grant.attemptId())
                .query(Timestamp.class).single().toInstant());
    }

    @ParameterizedTest
    @FieldSource("EXPIRED_TIMES")
    void testWhenCodeExpiredOrAtExpiryBoundary_thenRefuseConsumption(Instant expiresAt) {
        var grant = createCode(UUID.randomUUID(), newHash(), SCOPES, expiresAt);
        save(grant);

        assertFalse(inTenant(TENANT_ID, () -> codes.markConsumedIfValid(grant.codeHash(), NOW)));
        assertEquals(grant, inTenant(TENANT_ID, () -> codes.findByCodeHash(grant.codeHash()).orElseThrow()));
    }

    @Test
    void testWhenAnotherTenantUsesCodeHash_thenDenyLookupAndConsumption() {
        var grant = createCode(UUID.randomUUID(), newHash(), SCOPES, VALID_UNTIL);
        save(grant);

        assertTrue(inTenant(OTHER_TENANT_ID, () -> codes.findByCodeHash(grant.codeHash())).isEmpty());
        assertFalse(inTenant(OTHER_TENANT_ID, () -> codes.markConsumedIfValid(grant.codeHash(), NOW)));
        assertEquals(grant, inTenant(TENANT_ID, () -> codes.findByCodeHash(grant.codeHash()).orElseThrow()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void testWhenAttemptIdOrCodeHashReused_thenRejectInsertAndPreserveOriginal(boolean duplicateAttempt) {
        var original = createCode(UUID.randomUUID(), newHash(), SCOPES, VALID_UNTIL);
        save(original);
        var duplicate = createCode(duplicateAttempt ? original.attemptId() : UUID.randomUUID(),
                duplicateAttempt ? newHash() : original.codeHash(), SCOPES, VALID_UNTIL);

        assertThrows(DataIntegrityViolationException.class, () -> save(duplicate));

        assertEquals(original, inTenant(TENANT_ID, () -> codes.findByCodeHash(original.codeHash()).orElseThrow()));
        if (duplicateAttempt) {
            assertTrue(inTenant(TENANT_ID, () -> codes.findByCodeHash(duplicate.codeHash())).isEmpty());
        }
    }

    @Test
    void testWhenIssuanceRollsBack_thenLeaveCodeAvailableForConsumption() {
        var grant = createCode(UUID.randomUUID(), newHash(), SCOPES, VALID_UNTIL);
        save(grant);
        var failure = new InvalidRequestException(ROLLBACK_MESSAGE);

        assertSame(failure, assertThrows(InvalidRequestException.class, () -> inTenant(TENANT_ID, () -> {
            assertTrue(codes.markConsumedIfValid(grant.codeHash(), NOW));
            throw failure;
        })));

        assertEquals(grant, inTenant(TENANT_ID, () -> codes.findByCodeHash(grant.codeHash()).orElseThrow()));
        assertTrue(inTenant(TENANT_ID, () -> codes.markConsumedIfValid(grant.codeHash(), NOW)));
    }

    @Test
    void testWhenConsumptionHasNoTransaction_thenRejectBeforeUpdating() {
        TenantContext.callWithTenant(TENANT_ID, () -> {
            var codeHash = newHash();
            assertThrows(IllegalTransactionStateException.class, () -> codes.markConsumedIfValid(codeHash, NOW));
            return null;
        });
    }

    private void save(AuthorizationCodeGrant grant) {
        inTenant(TENANT_ID, () -> {
            codes.save(grant);
            return null;
        });
    }
}
