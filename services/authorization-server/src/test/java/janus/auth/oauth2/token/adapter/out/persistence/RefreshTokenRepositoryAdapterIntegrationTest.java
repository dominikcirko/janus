package janus.auth.oauth2.token.adapter.out.persistence;

import janus.auth.oauth2.testhelper.OAuthPersistenceTestSupport;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.IllegalTransactionStateException;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static janus.auth.oauth2.testdata.OAuthPersistenceTestDataFactory.SCOPES;
import static janus.auth.oauth2.testdata.OAuthPersistenceTestDataFactory.createRefreshGrant;
import static janus.auth.oauth2.testdata.OAuthPersistenceTestDataFactory.newHash;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RefreshTokenRepositoryAdapterIntegrationTest extends OAuthPersistenceTestSupport {

    private static final List<Set<String>> SCOPE_SETS = List.of(SCOPES, Set.of());
    private static final String TENANT_QUERY = "SELECT tenant_id FROM refresh_token WHERE token_hash = :hash";
    private static final String TOKEN_COUNT_QUERY = "SELECT count(*) FROM refresh_token WHERE token_hash = :hash";
    private static final String HASH_PARAMETER = "hash";
    private static final String ROLLBACK_MESSAGE = "Refresh operation failed";
    private static final long NO_TOKENS = 0L;

    @ParameterizedTest
    @FieldSource("SCOPE_SETS")
    void testWhenFamilyAndTokenSaved_thenRoundTripGrantAndCurrentTenant(Set<String> scopes) {
        var grant = createRefreshGrant(scopes, VALID_UNTIL);
        var hash = newHash();
        var familyId = inTenant(TENANT_ID, () -> {
            var id = tokens.createFamily(grant);
            tokens.saveToken(id, hash, VALID_UNTIL);
            return id;
        });

        var token = inTenant(TENANT_ID, () -> tokens.findByTokenHashForUpdate(hash).orElseThrow());

        assertEquals(familyId, token.familyId());
        assertEquals(hash, token.tokenHash());
        assertEquals(grant, token.grant());
        assertEquals(VALID_UNTIL, token.expiresAt());
        assertNull(token.consumedAt());
        assertNull(token.revokedAt());
        assertEquals(TENANT_ID, jdbc.sql(TENANT_QUERY).param(HASH_PARAMETER, hash).query(UUID.class).single());
    }

    @Test
    void testWhenTokenConsumed_thenPersistConsumptionAndRejectUnknownHash() {
        var hash = newHash();
        saveToken(hash);

        assertTrue(inTenant(TENANT_ID, () -> tokens.markConsumed(hash, NOW)));
        assertFalse(inTenant(TENANT_ID, () -> tokens.markConsumed(newHash(), NOW)));

        var token = inTenant(TENANT_ID, () -> tokens.findByTokenHashForUpdate(hash).orElseThrow());
        assertEquals(NOW, token.consumedAt());
    }

    @Test
    void testWhenFamilyRevokedAgain_thenKeepOriginalRevocationTime() {
        var hash = newHash();
        var familyId = saveToken(hash);
        inTenant(TENANT_ID, () -> {
            tokens.revokeFamily(familyId, NOW);
            return null;
        });
        inTenant(TENANT_ID, () -> {
            tokens.revokeFamily(familyId, VALID_UNTIL);
            return null;
        });

        assertEquals(NOW, inTenant(TENANT_ID, () -> tokens.findByTokenHashForUpdate(hash).orElseThrow()).revokedAt());
    }

    @Test
    void testWhenAnotherTenantUsesToken_thenDenyLookupConsumptionAndRevocation() {
        var hash = newHash();
        var familyId = saveToken(hash);

        assertTrue(inTenant(OTHER_TENANT_ID, () -> tokens.findByTokenHashForUpdate(hash)).isEmpty());
        assertFalse(inTenant(OTHER_TENANT_ID, () -> tokens.markConsumed(hash, NOW)));
        inTenant(OTHER_TENANT_ID, () -> {
            tokens.revokeFamily(familyId, NOW);
            return null;
        });

        var token = inTenant(TENANT_ID, () -> tokens.findByTokenHashForUpdate(hash).orElseThrow());
        assertNull(token.consumedAt());
        assertNull(token.revokedAt());
    }

    @Test
    void testWhenTokenReferencesAnotherTenantsFamily_thenForeignKeyRejectsInsert() {
        var familyId = saveToken(newHash());
        var foreignHash = newHash();

        assertThrows(DataIntegrityViolationException.class, () -> inTenant(OTHER_TENANT_ID, () -> {
            tokens.saveToken(familyId, foreignHash, VALID_UNTIL);
            return null;
        }));

        assertEquals(Long.valueOf(NO_TOKENS),
                jdbc.sql(TOKEN_COUNT_QUERY).param(HASH_PARAMETER, foreignHash).query(Long.class).single());
    }

    @Test
    void testWhenTransactionRollsBack_thenUndoConsumptionAndFamilyRevocation() {
        var hash = newHash();
        var familyId = saveToken(hash);
        var failure = new InvalidRequestException(ROLLBACK_MESSAGE);

        assertSame(failure, assertThrows(InvalidRequestException.class, () -> inTenant(TENANT_ID, () -> {
            assertTrue(tokens.markConsumed(hash, NOW));
            tokens.revokeFamily(familyId, NOW);
            throw failure;
        })));

        var token = inTenant(TENANT_ID, () -> tokens.findByTokenHashForUpdate(hash).orElseThrow());
        assertNull(token.consumedAt());
        assertNull(token.revokedAt());
    }

    @Test
    void testWhenTokenMissing_thenReturnEmpty() {
        assertTrue(inTenant(TENANT_ID, () -> tokens.findByTokenHashForUpdate(newHash())).isEmpty());
    }

    @Test
    void testWhenTokenLookupHasNoTransaction_thenReject() {
        TenantContext.callWithTenant(TENANT_ID, () -> {
            var tokenHash = newHash();
            assertThrows(IllegalTransactionStateException.class, () -> tokens.findByTokenHashForUpdate(tokenHash));
            return null;
        });
    }

    private UUID saveToken(String hash) {
        return inTenant(TENANT_ID, () -> {
            var id = tokens.createFamily(createRefreshGrant(SCOPES, VALID_UNTIL));
            tokens.saveToken(id, hash, VALID_UNTIL);
            return id;
        });
    }
}
