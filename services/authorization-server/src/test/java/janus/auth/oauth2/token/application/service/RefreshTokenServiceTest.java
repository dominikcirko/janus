package janus.auth.oauth2.token.application.service;

import janus.auth.properties.TokenExchangeProperties;
import janus.auth.properties.DashboardLoginProperties;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.auth.oauth2.token.application.port.out.TenantAccessVerifier;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.token.application.port.out.RefreshTokenRepository;
import janus.auth.oauth2.token.application.port.usecase.model.RefreshTokenGrant;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.auth.oauth2.token.domain.exception.TokenException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.Arguments;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static janus.auth.oauth2.token.testdata.RefreshTokenTestDataFactory.FAMILY_LIFETIME;
import static janus.auth.oauth2.token.testdata.RefreshTokenTestDataFactory.GRANTED_SCOPES;
import static janus.auth.oauth2.token.testdata.RefreshTokenTestDataFactory.PAST;
import static janus.auth.oauth2.token.testdata.RefreshTokenTestDataFactory.TEST_AUDIENCE;
import static janus.auth.oauth2.token.testdata.RefreshTokenTestDataFactory.TEST_FAMILY_ID;
import static janus.auth.oauth2.token.testdata.RefreshTokenTestDataFactory.TEST_NOW;
import static janus.auth.oauth2.token.testdata.RefreshTokenTestDataFactory.TEST_USER_ID;
import static janus.auth.oauth2.token.testdata.RefreshTokenTestDataFactory.TOKEN_LIFETIME;
import static janus.auth.oauth2.token.testdata.RefreshTokenTestDataFactory.WRITE_SCOPE;
import static janus.auth.oauth2.token.testdata.RefreshTokenTestDataFactory.createConsumedToken;
import static janus.auth.oauth2.token.testdata.RefreshTokenTestDataFactory.createGrantWithClientId;
import static janus.auth.oauth2.token.testdata.RefreshTokenTestDataFactory.createGrantWithExpiry;
import static janus.auth.oauth2.token.testdata.RefreshTokenTestDataFactory.createRevokedToken;
import static janus.auth.oauth2.token.testdata.RefreshTokenTestDataFactory.createToken;
import static janus.auth.oauth2.token.testdata.RefreshTokenTestDataFactory.createTokenWithExpiry;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CLIENT_ID;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_REFRESH_TOKEN;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_SCOPE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class RefreshTokenServiceTest {

    private static final UUID TARGET_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000501");
    private static final String HASH_ALGORITHM = "SHA-256";
    private static final String OTHER_CLIENT_ID = "another-client";
    private static final String EXTRA_SCOPE = "calendar:admin";
    private static final String SPACE = " ";
    private static final int TOKEN_SIZE_BYTES = 32;
    private static final Duration ACCESS_LIFETIME = Duration.parse("PT10M");
    private static final Duration SHORT_FAMILY_LIFETIME = Duration.parse("P1D");

    @Mock
    private RefreshTokenRepository repositoryMock;
    @Mock
    private TenantAccessVerifier tenantAccessVerifierMock;

    private RefreshTokenService service;
    private RegisteredClient client;
    private String tokenHash;
    private MockedStatic<Instant> clock;

    @BeforeEach
    void setUp() throws Exception {
        service = new RefreshTokenService(repositoryMock, new TokenExchangeProperties(TEST_AUDIENCE,
                ACCESS_LIFETIME, TOKEN_LIFETIME, FAMILY_LIFETIME), tenantAccessVerifierMock);
        client = RegisteredClient.builder().clientId(TEST_CLIENT_ID)
                .grantTypes(Set.of(GrantType.AUTHORIZATION_CODE, GrantType.REFRESH_TOKEN))
                .scopes(Set.of(TEST_SCOPE, WRITE_SCOPE, EXTRA_SCOPE)).build();
        tokenHash = hash(TEST_REFRESH_TOKEN);
        clock = mockStatic(Instant.class, CALLS_REAL_METHODS);
        clock.when(Instant::now).thenReturn(TEST_NOW);
    }

    @AfterEach
    void tearDown() {
        clock.close();
    }

    @Test
    void testWhenSelectedTenantGrantRotated_thenKeepTargetAndOriginalPermissions() throws Exception {
        var grant = new RefreshTokenGrant(TEST_USER_ID, TEST_CLIENT_ID, TEST_AUDIENCE, GRANTED_SCOPES,
                TEST_NOW.plus(FAMILY_LIFETIME), TARGET_TENANT_ID);
        var dashboard = RegisteredClient.builder().clientId(TEST_CLIENT_ID)
                .grantTypes(Set.of(GrantType.REFRESH_TOKEN)).scopes(Set.of(DashboardLoginProperties.ACCESS_SCOPE)).build();
        when(repositoryMock.findByTokenHashForUpdate(tokenHash)).thenReturn(Optional.of(createToken(tokenHash, grant)));
        when(tenantAccessVerifierMock.hasAccess(TARGET_TENANT_ID, TEST_USER_ID)).thenReturn(true);
        when(repositoryMock.markConsumed(tokenHash, TEST_NOW)).thenReturn(true);

        var result = service.rotate(TEST_REFRESH_TOKEN, null, dashboard).orElseThrow();

        assertEquals(TARGET_TENANT_ID, result.targetTenantId());
        assertEquals(GRANTED_SCOPES, result.scopes());
        assertNotEquals(TEST_REFRESH_TOKEN, result.refreshToken());
        verify(repositoryMock).saveToken(TEST_FAMILY_ID, hash(result.refreshToken()), TEST_NOW.plus(TOKEN_LIFETIME));
        verify(repositoryMock, never()).createFamily(any());
    }

    @Test
    void testWhenSelectedTenantMembershipRevoked_thenRevokeFamilyWithoutRotating() {
        var grant = new RefreshTokenGrant(TEST_USER_ID, TEST_CLIENT_ID, TEST_AUDIENCE, GRANTED_SCOPES,
                TEST_NOW.plus(FAMILY_LIFETIME), TARGET_TENANT_ID);
        when(repositoryMock.findByTokenHashForUpdate(tokenHash)).thenReturn(Optional.of(createToken(tokenHash, grant)));
        when(tenantAccessVerifierMock.hasAccess(TARGET_TENANT_ID, TEST_USER_ID)).thenReturn(false);

        assertTrue(service.rotate(TEST_REFRESH_TOKEN, null, client).isEmpty());

        verify(repositoryMock).revokeFamily(TEST_FAMILY_ID, TEST_NOW);
        verify(repositoryMock, never()).markConsumed(any(), any());
        verify(repositoryMock, never()).saveToken(any(), any(), any());
    }

    @Test
    void testWhenSelectedTenantLookupFails_thenLeaveRefreshGrantAvailableForRetry() {
        var grant = new RefreshTokenGrant(TEST_USER_ID, TEST_CLIENT_ID, TEST_AUDIENCE, GRANTED_SCOPES,
                TEST_NOW.plus(FAMILY_LIFETIME), TARGET_TENANT_ID);
        var failure = new InvalidServiceResponseException("Tenancy unavailable");
        when(repositoryMock.findByTokenHashForUpdate(tokenHash)).thenReturn(Optional.of(createToken(tokenHash, grant)));
        when(tenantAccessVerifierMock.hasAccess(TARGET_TENANT_ID, TEST_USER_ID)).thenThrow(failure);

        assertSame(failure, assertThrows(InvalidServiceResponseException.class,
                () -> service.rotate(TEST_REFRESH_TOKEN, null, client)));

        verify(repositoryMock, never()).revokeFamily(any(), any());
        verify(repositoryMock, never()).markConsumed(any(), any());
        verify(repositoryMock, never()).saveToken(any(), any(), any());
    }

    @Test
    void testWhenClientHasNoRefreshGrant_thenDoNotCreateFamily() {
        var clientWithoutRefresh = RegisteredClient.builder().clientId(TEST_CLIENT_ID)
                .grantTypes(Set.of(GrantType.AUTHORIZATION_CODE)).build();

        assertNull(service.issueInitial(TEST_USER_ID, clientWithoutRefresh, GRANTED_SCOPES));

        verifyNoInteractions(repositoryMock);
    }

    @ParameterizedTest
    @MethodSource("familyLifetimes")
    void testWhenInitialTokenIssued_thenSaveFamilyAndOnlyTokenHashWithCappedExpiry(
            Duration familyLifetime, Duration expectedTokenLifetime)
            throws Exception {
        service = new RefreshTokenService(repositoryMock, new TokenExchangeProperties(TEST_AUDIENCE,
                ACCESS_LIFETIME, TOKEN_LIFETIME, familyLifetime), tenantAccessVerifierMock);
        when(repositoryMock.createFamily(any(RefreshTokenGrant.class))).thenReturn(TEST_FAMILY_ID);

        var rawToken = service.issueInitial(TEST_USER_ID, client, GRANTED_SCOPES);

        var grantCaptor = ArgumentCaptor.forClass(RefreshTokenGrant.class);
        var order = inOrder(repositoryMock);
        order.verify(repositoryMock).createFamily(grantCaptor.capture());
        assertEquals(new RefreshTokenGrant(TEST_USER_ID, TEST_CLIENT_ID, TEST_AUDIENCE,
                GRANTED_SCOPES, TEST_NOW.plus(familyLifetime)), grantCaptor.getValue());
        order.verify(repositoryMock).saveToken(TEST_FAMILY_ID, hash(rawToken), TEST_NOW.plus(expectedTokenLifetime));
        assertEquals(TOKEN_SIZE_BYTES, Base64.getUrlDecoder().decode(rawToken).length);
    }

    @ParameterizedTest
    @MethodSource("rotationScopes")
    void testWhenTokenValid_thenConsumeAndReplaceWithinSameFamily(String requestedScope, Set<String> expectedScopes)
            throws Exception {
        when(repositoryMock.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.of(createToken(tokenHash, createGrantWithClientId(TEST_CLIENT_ID))));
        when(repositoryMock.markConsumed(tokenHash, TEST_NOW)).thenReturn(true);

        var result = service.rotate(TEST_REFRESH_TOKEN, requestedScope, client).orElseThrow();

        assertEquals(TEST_USER_ID, result.userId());
        assertEquals(TEST_AUDIENCE, result.audience());
        assertEquals(expectedScopes, result.scopes());
        assertNotEquals(TEST_REFRESH_TOKEN, result.refreshToken());
        assertEquals(TOKEN_SIZE_BYTES, Base64.getUrlDecoder().decode(result.refreshToken()).length);
        var order = inOrder(repositoryMock);
        order.verify(repositoryMock).findByTokenHashForUpdate(tokenHash);
        order.verify(repositoryMock).markConsumed(tokenHash, TEST_NOW);
        order.verify(repositoryMock).saveToken(TEST_FAMILY_ID, hash(result.refreshToken()), TEST_NOW.plus(TOKEN_LIFETIME));
        verify(repositoryMock, never()).createFamily(any());
        verify(repositoryMock, never()).revokeFamily(any(), any());
    }

    @Test
    void testWhenFamilyExpiresSoon_thenReplacementDoesNotExtendFamilyLifetime() throws Exception {
        var familyExpiry = TEST_NOW.plus(SHORT_FAMILY_LIFETIME);
        when(repositoryMock.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.of(createToken(tokenHash, createGrantWithExpiry(familyExpiry))));
        when(repositoryMock.markConsumed(tokenHash, TEST_NOW)).thenReturn(true);

        var result = service.rotate(TEST_REFRESH_TOKEN, null, client).orElseThrow();

        verify(repositoryMock).saveToken(TEST_FAMILY_ID, hash(result.refreshToken()), familyExpiry);
    }

    @Test
    void testWhenRefreshTokenUnknown_thenRejectWithoutWrites() {
        when(repositoryMock.findByTokenHashForUpdate(tokenHash)).thenReturn(Optional.empty());

        assertRotationRejected(null, TokenError.INVALID_GRANT);
    }

    @Test
    void testWhenTokenBelongsToAnotherClient_thenRejectWithoutRevokingItsFamily() {
        when(repositoryMock.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.of(createToken(tokenHash, createGrantWithClientId(OTHER_CLIENT_ID))));

        assertRotationRejected(null, TokenError.INVALID_GRANT);
    }

    @Test
    void testWhenFamilyRevoked_thenRejectWithoutReplacement() {
        when(repositoryMock.findByTokenHashForUpdate(tokenHash)).thenReturn(Optional.of(createRevokedToken(tokenHash)));

        assertRotationRejected(null, TokenError.INVALID_GRANT);
    }

    @ParameterizedTest
    @MethodSource("expiredTimes")
    void testWhenFamilyExpiredIncludingExactExpiry_thenRejectWithoutWrites(Instant expiry) {
        when(repositoryMock.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.of(createToken(tokenHash, createGrantWithExpiry(expiry))));

        assertRotationRejected(null, TokenError.INVALID_GRANT);
    }

    @ParameterizedTest
    @MethodSource("expiredTimes")
    void testWhenUnconsumedTokenExpiredIncludingExactExpiry_thenRejectWithoutRevocation(Instant expiry) {
        when(repositoryMock.findByTokenHashForUpdate(tokenHash)).thenReturn(Optional.of(createTokenWithExpiry(tokenHash, expiry)));

        assertRotationRejected(null, TokenError.INVALID_GRANT);
    }

    @ParameterizedTest
    @MethodSource("consumedTokenExpiries")
    void testWhenConsumedTokenReusedEvenAfterTokenExpiry_thenRevokeFamilyAndReturnEmpty(Instant expiry) {
        when(repositoryMock.findByTokenHashForUpdate(tokenHash)).thenReturn(Optional.of(createConsumedToken(tokenHash, expiry)));

        assertTrue(service.rotate(TEST_REFRESH_TOKEN, null, client).isEmpty());

        verify(repositoryMock).revokeFamily(TEST_FAMILY_ID, TEST_NOW);
        verify(repositoryMock, never()).markConsumed(any(), any());
        verify(repositoryMock, never()).saveToken(any(), any(), any());
    }

    @ParameterizedTest
    @MethodSource("invalidScopes")
    void testWhenScopeMalformedOrBroaderThanGrant_thenRejectBeforeConsumption(String scope) {
        when(repositoryMock.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.of(createToken(tokenHash, createGrantWithClientId(TEST_CLIENT_ID))));

        assertRotationRejected(scope, TokenError.INVALID_SCOPE);
    }

    @Test
    void testWhenClientLostGrantedScope_thenRejectOmittedScopeRequest() {
        client = RegisteredClient.builder().clientId(TEST_CLIENT_ID).scopes(Set.of(TEST_SCOPE)).build();
        when(repositoryMock.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.of(createToken(tokenHash, createGrantWithClientId(TEST_CLIENT_ID))));

        assertRotationRejected(null, TokenError.INVALID_SCOPE);
    }

    @Test
    void testWhenConsumptionFails_thenRejectWithoutReplacement() {
        when(repositoryMock.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.of(createToken(tokenHash, createGrantWithClientId(TEST_CLIENT_ID))));
        when(repositoryMock.markConsumed(tokenHash, TEST_NOW)).thenReturn(false);

        var failure = assertThrows(TokenException.class, () -> service.rotate(TEST_REFRESH_TOKEN, null, client));

        assertEquals(TokenError.INVALID_GRANT.value(), failure.getErrorCode());
        verify(repositoryMock, never()).saveToken(any(), any(), any());
        verify(repositoryMock, never()).revokeFamily(any(), any());
    }

    @Test
    void testWhenRevocationTokenUnknown_thenDoNothing() {
        when(repositoryMock.findByTokenHashForUpdate(tokenHash)).thenReturn(Optional.empty());

        service.revoke(TEST_REFRESH_TOKEN, client);

        verify(repositoryMock, never()).revokeFamily(any(), any());
    }

    @Test
    void testWhenRevocationTokenKnown_thenRevokeWholeFamily() {
        when(repositoryMock.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.of(createToken(tokenHash, createGrantWithClientId(TEST_CLIENT_ID))));

        service.revoke(TEST_REFRESH_TOKEN, client);

        verify(repositoryMock).revokeFamily(TEST_FAMILY_ID, TEST_NOW);
        verify(repositoryMock, never()).markConsumed(any(), any());
        verify(repositoryMock, never()).saveToken(any(), any(), any());
    }

    @Test
    void testWhenRevocationTargetsAnotherClientsToken_thenRejectWithoutRevokingFamily() {
        when(repositoryMock.findByTokenHashForUpdate(tokenHash))
                .thenReturn(Optional.of(createToken(tokenHash, createGrantWithClientId(OTHER_CLIENT_ID))));

        var failure = assertThrows(TokenException.class, () -> service.revoke(TEST_REFRESH_TOKEN, client));

        assertEquals(TokenError.INVALID_CLIENT.value(), failure.getErrorCode());
        verify(repositoryMock, never()).revokeFamily(any(), any());
    }

    private void assertRotationRejected(String scope, TokenError error) {
        var failure = assertThrows(TokenException.class, () -> service.rotate(TEST_REFRESH_TOKEN, scope, client));

        assertEquals(error.value(), failure.getErrorCode());
        verify(repositoryMock, never()).markConsumed(any(), any());
        verify(repositoryMock, never()).saveToken(any(), any(), any());
        verify(repositoryMock, never()).createFamily(any());
        verify(repositoryMock, never()).revokeFamily(any(), any());
    }

    private String hash(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance(HASH_ALGORITHM).digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    private static Stream<Arguments> familyLifetimes() {
        return Stream.of(Arguments.of(FAMILY_LIFETIME, TOKEN_LIFETIME),
                Arguments.of(SHORT_FAMILY_LIFETIME, SHORT_FAMILY_LIFETIME));
    }

    private static Stream<Arguments> rotationScopes() {
        return Stream.of(
                Arguments.of(null, GRANTED_SCOPES),
                Arguments.of(TEST_SCOPE, Set.of(TEST_SCOPE)),
                Arguments.of(TEST_SCOPE + SPACE + TEST_SCOPE, Set.of(TEST_SCOPE)));
    }

    private static Stream<Instant> expiredTimes() {
        return Stream.of(PAST, TEST_NOW);
    }

    private static Stream<Instant> consumedTokenExpiries() {
        return Stream.of(PAST, TEST_NOW.plus(TOKEN_LIFETIME));
    }

    private static Stream<String> invalidScopes() {
        return Stream.of("", SPACE, TEST_SCOPE + SPACE, SPACE + TEST_SCOPE,
                TEST_SCOPE + SPACE + SPACE + WRITE_SCOPE, TEST_SCOPE + "\t" + WRITE_SCOPE,
                TEST_SCOPE + "\"", EXTRA_SCOPE);
    }
}
