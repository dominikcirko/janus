package janus.auth.oauth2.token.application.service;

import janus.auth.properties.TokenExchangeProperties;
import janus.auth.properties.DashboardLoginProperties;
import janus.auth.oauth2.client.application.port.out.ClientTenantLookup;
import janus.auth.oauth2.token.application.port.out.TenantAccessVerifier;
import janus.auth.jose.jwt.application.port.in.usecase.TokenServiceUseCase;
import janus.auth.jose.jwt.domain.model.TokenIssuanceContext;
import janus.auth.oauth2.authorization.application.port.out.AuthorizationCodeRepository;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationCodeGrant;
import janus.auth.oauth2.authorization.application.service.UserScopeValidator;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.application.service.ClientTenantResolver;
import janus.auth.oauth2.common.type.CodeChallengeMethod;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.token.application.port.out.TenantIssuerLookup;
import janus.auth.oauth2.token.application.port.usecase.RefreshTokenUseCase;
import janus.auth.oauth2.token.application.port.usecase.model.TokenGrant;
import janus.auth.oauth2.token.application.port.usecase.model.TokenInput;
import janus.auth.oauth2.token.application.port.usecase.model.TokenOutput;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.auth.oauth2.token.domain.exception.TokenException;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.security.authorization.JanusApiScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod.NONE;
import static janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod.CLIENT_SECRET_BASIC;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CLIENT_ID;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CLIENT_SECRET;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CODE;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CODE_VERIFIER;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_REDIRECT_URI;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_REFRESH_TOKEN;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.createInputWithAuthenticationMethod;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.createInputWithClientId;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.createInputWithCode;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.createInputWithCodeVerifier;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.createInputWithGrantType;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.createInputWithRedirectUri;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.createRefreshInputWithToken;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.createRefreshInputWithScope;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class TokenExchangeServiceTest {

    private static final UUID TEST_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID TEST_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID TEST_ATTEMPT_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final Instant TEST_NOW = Instant.parse("2026-12-09T00:00:00Z");
    private static final Duration ACCESS_LIFETIME = Duration.parse("PT10M");
    private static final Duration CODE_LIFETIME = Duration.parse("PT5M");
    private static final String TEST_AUDIENCE = "janus-api";
    private static final String TEST_ISSUER = "https://authorization.example.com/tenant";
    private static final String TEST_ACCESS_TOKEN = "test-access-token";
    private static final String TOKEN_TYPE = "Bearer";
    private static final String REFRESH_AUDIENCE = "original-refresh-audience";
    private static final String REPLACEMENT_REFRESH_TOKEN = "replacement-refresh-token";
    private static final String TEST_CODE_CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";
    private static final String HASH_ALGORITHM = "SHA-256";
    private static final String VERIFIER_CHARACTER = "v";
    private static final int MIN_VERIFIER_LENGTH = 43;
    private static final int MAX_VERIFIER_LENGTH = 128;
    private static final int SHORT_VERIFIER_LENGTH = 42;
    private static final int LONG_VERIFIER_LENGTH = 129;
    private static final int TRANSACTION_DEFINITION_ARGUMENT_INDEX = 0;
    private static final Set<String> SCOPES = Set.of(JanusApiScope.PASSWORDS_RESET.value());

    @Mock
    private TokenClientAuthenticator authenticatorMock;
    @Mock
    private ClientTenantResolver tenantResolverMock;
    @Mock
    private AuthorizationCodeRepository codeRepositoryMock;
    @Mock
    private RefreshTokenUseCase refreshTokenServiceMock;
    @Mock
    private TokenServiceUseCase tokenServiceMock;
    @Mock
    private TenantIssuerLookup issuerLookupMock;
    @Mock
    private UserScopeValidator scopeValidatorMock;
    @Mock
    private PlatformTransactionManager transactionManagerMock;
    @Mock
    private TransactionStatus transactionStatusMock;
    @Mock
    private ClientTenantLookup clientTenantLookupMock;
    @Mock
    private TenantAccessVerifier tenantAccessVerifierMock;

    private TokenExchangeService service;
    private MockedStatic<Instant> clock;
    private RegisteredClient client;
    private TokenInput input;
    private AuthorizationCodeGrant grant;
    private String codeHash;

    @BeforeEach
    void setUp() throws Exception {
        var properties = new TokenExchangeProperties(TEST_AUDIENCE, ACCESS_LIFETIME,
                Duration.parse("P30D"), Duration.parse("P90D"));
        service = new TokenExchangeService(authenticatorMock, tenantResolverMock, codeRepositoryMock,
                refreshTokenServiceMock, tokenServiceMock, issuerLookupMock, scopeValidatorMock,
                properties, transactionManagerMock, new DashboardLoginProperties(TEST_CLIENT_ID),
                clientTenantLookupMock, tenantAccessVerifierMock);
        client = RegisteredClient.builder().clientId(TEST_CLIENT_ID)
                .grantTypes(Set.of(GrantType.AUTHORIZATION_CODE, GrantType.REFRESH_TOKEN))
                .scopes(SCOPES).build();
        input = new TokenInput(GrantType.AUTHORIZATION_CODE.value(), TEST_CODE, TEST_REDIRECT_URI,
                TEST_CODE_VERIFIER, TEST_CLIENT_ID, null, NONE, null, null);
        codeHash = HexFormat.of().formatHex(MessageDigest.getInstance(HASH_ALGORITHM)
                .digest(TEST_CODE.getBytes(StandardCharsets.UTF_8)));
        grant = new AuthorizationCodeGrant(TEST_ATTEMPT_ID, codeHash, TEST_USER_ID, TEST_CLIENT_ID,
                URI.create(TEST_REDIRECT_URI), SCOPES, TEST_CODE_CHALLENGE, CodeChallengeMethod.S256,
                TEST_NOW.plus(CODE_LIFETIME));
        clock = mockStatic(Instant.class, CALLS_REAL_METHODS);
        clock.when(Instant::now).thenReturn(TEST_NOW);
    }

    @AfterEach
    void tearDown() {
        clock.close();
        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenCodeGrantValid_thenConsumeBeforeIssuanceAndCommitInSelectedTenant() {
        stubCodeLookup(grant);
        stubConsumption();
        stubIssuance();

        var output = service.exchange(input);

        assertEquals(new TokenOutput(TEST_ACCESS_TOKEN, TOKEN_TYPE, ACCESS_LIFETIME.toSeconds(), SCOPES, TEST_REFRESH_TOKEN), output);
        var contextCaptor = ArgumentCaptor.forClass(TokenIssuanceContext.class);
        verify(tokenServiceMock).issueAccessJwt(contextCaptor.capture(), eq(TEST_CLIENT_ID), eq(SCOPES));
        assertEquals(new TokenIssuanceContext(TEST_ISSUER, TEST_USER_ID.toString(), TEST_AUDIENCE,
                ACCESS_LIFETIME, Map.of()), contextCaptor.getValue());
        var order = inOrder(codeRepositoryMock, refreshTokenServiceMock, tokenServiceMock, transactionManagerMock);
        order.verify(codeRepositoryMock).findByCodeHash(codeHash);
        order.verify(codeRepositoryMock).markConsumedIfValid(codeHash, TEST_NOW);
        order.verify(refreshTokenServiceMock).issueInitial(TEST_USER_ID, client, SCOPES);
        order.verify(tokenServiceMock).issueAccessJwt(any(TokenIssuanceContext.class), eq(TEST_CLIENT_ID), eq(SCOPES));
        order.verify(transactionManagerMock).commit(transactionStatusMock);
        verify(transactionManagerMock, never()).rollback(any());
    }

    @Test
    void testWhenBasicClientExchangesCode_thenForwardSecretAndAuthenticationMethod() {
        input = new TokenInput(input.grantType(), TEST_CODE, TEST_REDIRECT_URI, TEST_CODE_VERIFIER,
                TEST_CLIENT_ID, TEST_CLIENT_SECRET, CLIENT_SECRET_BASIC, null, null);
        stubCodeLookup(grant);
        stubConsumption();
        stubIssuance();

        assertEquals(TEST_ACCESS_TOKEN, service.exchange(input).accessToken());

        verify(authenticatorMock).authenticate(TEST_CLIENT_ID, TEST_CLIENT_SECRET, CLIENT_SECRET_BASIC);
        verify(transactionManagerMock).commit(transactionStatusMock);
    }

    @Test
    void testWhenClientAuthenticationFails_thenRollbackBeforeAccessingGrant() {
        when(tenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(transactionManagerMock.getTransaction(any(TransactionDefinition.class))).thenReturn(transactionStatusMock);
        when(authenticatorMock.authenticate(TEST_CLIENT_ID, null, NONE))
                .thenThrow(new TokenException(TokenError.INVALID_CLIENT, "Invalid client credentials"));

        assertError(input, TokenError.INVALID_CLIENT);

        verify(transactionManagerMock).rollback(transactionStatusMock);
        verifyNoInteractions(codeRepositoryMock, refreshTokenServiceMock, tokenServiceMock, issuerLookupMock, scopeValidatorMock);
    }

    @ParameterizedTest
    @MethodSource("invalidRequests")
    void testWhenRequiredRequestFieldMissing_thenRejectBeforeTenantLookupOrTransaction(TokenInput request) {
        assertError(request, TokenError.INVALID_REQUEST);

        verifyNoInteractions(tenantResolverMock, transactionManagerMock, authenticatorMock, codeRepositoryMock,
                refreshTokenServiceMock, tokenServiceMock, issuerLookupMock, scopeValidatorMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"client_credentials", "unknown-grant"})
    void testWhenGrantTypeUnsupported_thenRejectBeforeTenantLookup(String grantType) {
        var request = new TokenInput(grantType, null, null, null, TEST_CLIENT_ID, null, NONE, null, null);

        assertError(request, TokenError.UNSUPPORTED_GRANT_TYPE);

        verifyNoInteractions(tenantResolverMock, transactionManagerMock, authenticatorMock);
    }

    @Test
    void testWhenClientTenantRejected_thenReturnInvalidClientBeforeTransaction() {
        when(tenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenThrow(new InvalidRequestException("Unknown client"));

        assertError(input, TokenError.INVALID_CLIENT);

        verifyNoInteractions(transactionManagerMock, authenticatorMock, codeRepositoryMock, tokenServiceMock);
    }

    @Test
    void testWhenClientDoesNotPermitGrantType_thenRollbackWithoutCodeLookup() {
        client = RegisteredClient.builder().clientId(TEST_CLIENT_ID).grantTypes(Set.of(GrantType.REFRESH_TOKEN)).build();
        stubClientAuthentication();

        assertError(input, TokenError.UNAUTHORIZED_CLIENT);

        verifyNoInteractions(codeRepositoryMock, refreshTokenServiceMock, tokenServiceMock);
        verify(transactionManagerMock).rollback(transactionStatusMock);
    }

    @Test
    void testWhenCodeUnknown_thenRollbackWithoutConsumptionOrIssuance() {
        stubClientAuthentication();
        when(codeRepositoryMock.findByCodeHash(codeHash)).thenReturn(Optional.empty());

        assertError(input, TokenError.INVALID_GRANT);

        verify(codeRepositoryMock, never()).markConsumedIfValid(any(), any());
        verifyNoInteractions(refreshTokenServiceMock, tokenServiceMock, issuerLookupMock, scopeValidatorMock);
        verify(transactionManagerMock).rollback(transactionStatusMock);
    }

    @ParameterizedTest
    @MethodSource("expiredTimes")
    void testWhenCodeExpiredIncludingExactExpiry_thenRejectBeforeConsumption(Instant expiry) {
        var expired = new AuthorizationCodeGrant(TEST_ATTEMPT_ID, codeHash, TEST_USER_ID, TEST_CLIENT_ID,
                grant.redirectUri(), SCOPES, TEST_CODE_CHALLENGE, CodeChallengeMethod.S256, expiry);
        stubCodeLookup(expired);

        assertInvalidGrantBeforeConsumption(input);
    }

    @Test
    void testWhenCodeBelongsToAnotherClient_thenRejectBeforeConsumption() {
        var foreignGrant = new AuthorizationCodeGrant(TEST_ATTEMPT_ID, codeHash, TEST_USER_ID, "another-client",
                grant.redirectUri(), SCOPES, TEST_CODE_CHALLENGE, CodeChallengeMethod.S256, grant.expiresAt());
        stubCodeLookup(foreignGrant);

        assertInvalidGrantBeforeConsumption(input);
    }

    @Test
    void testWhenRedirectDiffersFromOriginal_thenRejectBeforeConsumption() {
        stubCodeLookup(grant);
        var request = new TokenInput(input.grantType(), TEST_CODE, TEST_REDIRECT_URI + "/", TEST_CODE_VERIFIER,
                TEST_CLIENT_ID, null, NONE, null, null);

        assertInvalidGrantBeforeConsumption(request);
    }

    @Test
    void testWhenClientNoLongerPermitsGrantedScope_thenRejectBeforeConsumption() {
        client = RegisteredClient.builder().clientId(TEST_CLIENT_ID)
                .grantTypes(Set.of(GrantType.AUTHORIZATION_CODE)).scopes(Set.of()).build();
        stubCodeLookup(grant);

        assertInvalidGrantBeforeConsumption(input);
    }

    @ParameterizedTest
    @MethodSource("invalidVerifiers")
    void testWhenVerifierMalformedOrDoesNotMatchChallenge_thenRejectBeforeConsumption(String verifier) {
        stubCodeLookup(grant);
        var request = new TokenInput(input.grantType(), TEST_CODE, TEST_REDIRECT_URI, verifier,
                TEST_CLIENT_ID, null, NONE, null, null);

        assertInvalidGrantBeforeConsumption(request);
    }

    @ParameterizedTest
    @MethodSource("boundaryVerifiers")
    void testWhenVerifierAtAllowedLengthBoundary_thenAcceptMatchingS256Challenge(String verifier) throws Exception {
        var challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance(HASH_ALGORITHM).digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        var matching = new AuthorizationCodeGrant(TEST_ATTEMPT_ID, codeHash, TEST_USER_ID, TEST_CLIENT_ID,
                grant.redirectUri(), SCOPES, challenge, CodeChallengeMethod.S256, grant.expiresAt());
        stubCodeLookup(matching);
        stubConsumption();
        stubIssuance();
        var request = new TokenInput(input.grantType(), TEST_CODE, TEST_REDIRECT_URI, verifier,
                TEST_CLIENT_ID, null, NONE, null, null);

        assertEquals(TEST_ACCESS_TOKEN, service.exchange(request).accessToken());

        verify(transactionManagerMock).commit(transactionStatusMock);
    }

    @Test
    void testWhenAtomicConsumptionFails_thenRollbackWithoutIssuingTokens() {
        stubCodeLookup(grant);
        when(codeRepositoryMock.markConsumedIfValid(codeHash, TEST_NOW)).thenReturn(false);

        assertError(input, TokenError.INVALID_GRANT);

        verifyNoInteractions(refreshTokenServiceMock, tokenServiceMock, issuerLookupMock, scopeValidatorMock);
        verify(transactionManagerMock).rollback(transactionStatusMock);
    }

    @Test
    void testWhenUserPermissionsRevoked_thenRejectCodeGrantAndRequestRollback() {
        stubCodeLookup(grant);
        stubConsumption();
        when(scopeValidatorMock.exceedsAllowedScopes(TEST_TENANT_ID, TEST_USER_ID, SCOPES)).thenReturn(true);

        assertError(input, TokenError.INVALID_GRANT);

        verifyNoInteractions(tokenServiceMock, issuerLookupMock);
        verify(transactionManagerMock).rollback(transactionStatusMock);
    }

    @Test
    void testWhenAuthorityTenantMissing_thenRejectGrantAndRequestRollback() {
        stubCodeLookup(grant);
        stubConsumption();
        when(scopeValidatorMock.exceedsAllowedScopes(TEST_TENANT_ID, TEST_USER_ID, SCOPES))
                .thenThrow(new InvalidRequestException("Authorization tenant no longer exists"));

        assertError(input, TokenError.INVALID_GRANT);

        verifyNoInteractions(tokenServiceMock, issuerLookupMock);
        verify(transactionManagerMock).rollback(transactionStatusMock);
    }

    @Test
    void testWhenSigningFailsAfterConsumption_thenRequestRollbackInsteadOfCommit() {
        stubCodeLookup(grant);
        stubConsumption();
        when(scopeValidatorMock.exceedsAllowedScopes(TEST_TENANT_ID, TEST_USER_ID, SCOPES)).thenReturn(false);
        when(issuerLookupMock.getIssuer(TEST_TENANT_ID)).thenReturn(TEST_ISSUER);
        var failure = new IllegalStateException("Signing key is unavailable");
        when(tokenServiceMock.issueAccessJwt(any(TokenIssuanceContext.class), eq(TEST_CLIENT_ID), eq(SCOPES)))
                .thenThrow(failure);

        assertSame(failure, assertThrows(IllegalStateException.class, () -> service.exchange(input)));

        verify(transactionManagerMock).rollback(transactionStatusMock);
        verify(transactionManagerMock, never()).commit(any());
    }

    @Test
    void testWhenRefreshRotationSucceeds_thenPreserveGrantAudienceScopesAndReplacementToken() {
        stubClientAuthentication();
        var requestedScope = JanusApiScope.PASSWORDS_RESET.value();
        var approvedGrant = new TokenGrant(TEST_USER_ID, REFRESH_AUDIENCE, SCOPES, REPLACEMENT_REFRESH_TOKEN);
        when(refreshTokenServiceMock.rotate(TEST_REFRESH_TOKEN, requestedScope, client)).thenReturn(Optional.of(approvedGrant));
        stubIssuance();

        var output = service.exchange(createRefreshInputWithScope(requestedScope));

        assertEquals(new TokenOutput(TEST_ACCESS_TOKEN, TOKEN_TYPE, ACCESS_LIFETIME.toSeconds(),
                SCOPES, REPLACEMENT_REFRESH_TOKEN), output);
        var contextCaptor = ArgumentCaptor.forClass(TokenIssuanceContext.class);
        verify(tokenServiceMock).issueAccessJwt(contextCaptor.capture(), eq(TEST_CLIENT_ID), eq(SCOPES));
        assertEquals(REFRESH_AUDIENCE, contextCaptor.getValue().audience());
        assertEquals(TEST_USER_ID.toString(), contextCaptor.getValue().subject());
        verify(refreshTokenServiceMock, never()).issueInitial(any(), any(), any());
        verifyNoInteractions(codeRepositoryMock);
        verify(transactionManagerMock).commit(transactionStatusMock);
    }

    @Test
    void testWhenRefreshReuseReported_thenCommitBeforeReturningInvalidGrant() {
        stubClientAuthentication();
        when(refreshTokenServiceMock.rotate(TEST_REFRESH_TOKEN, null, client)).thenReturn(Optional.empty());
        var request = new TokenInput(GrantType.REFRESH_TOKEN.value(), null, null, null,
                TEST_CLIENT_ID, null, NONE, TEST_REFRESH_TOKEN, null);

        assertError(request, TokenError.INVALID_GRANT);

        verify(transactionManagerMock).commit(transactionStatusMock);
        verify(transactionManagerMock, never()).rollback(any());
        verifyNoInteractions(codeRepositoryMock, tokenServiceMock, issuerLookupMock, scopeValidatorMock);
    }

    @Test
    void testWhenRefreshGrantExceedsCurrentPermissions_thenReturnInvalidScopeAndRollback() {
        stubClientAuthentication();
        when(refreshTokenServiceMock.rotate(TEST_REFRESH_TOKEN, null, client))
                .thenReturn(Optional.of(new TokenGrant(TEST_USER_ID, TEST_AUDIENCE, SCOPES, TEST_REFRESH_TOKEN)));
        when(scopeValidatorMock.exceedsAllowedScopes(TEST_TENANT_ID, TEST_USER_ID, SCOPES)).thenReturn(true);
        var request = new TokenInput(GrantType.REFRESH_TOKEN.value(), null, null, null,
                TEST_CLIENT_ID, null, NONE, TEST_REFRESH_TOKEN, null);

        assertError(request, TokenError.INVALID_SCOPE);

        verify(transactionManagerMock).rollback(transactionStatusMock);
        verifyNoInteractions(codeRepositoryMock, tokenServiceMock, issuerLookupMock);
    }

    private void stubClientAuthentication() {
        when(tenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(transactionManagerMock.getTransaction(any(TransactionDefinition.class))).thenAnswer(invocation -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            TransactionDefinition definition = invocation.getArgument(TRANSACTION_DEFINITION_ARGUMENT_INDEX);
            assertEquals(TransactionDefinition.PROPAGATION_REQUIRES_NEW, definition.getPropagationBehavior());
            return transactionStatusMock;
        });
        when(authenticatorMock.authenticate(input.clientId(), input.clientSecret(), input.authenticationMethod())).thenReturn(client);
    }

    private void stubCodeLookup(AuthorizationCodeGrant codeGrant) {
        stubClientAuthentication();
        when(codeRepositoryMock.findByCodeHash(codeHash)).thenReturn(Optional.of(codeGrant));
    }

    private void stubConsumption() {
        when(codeRepositoryMock.markConsumedIfValid(codeHash, TEST_NOW)).thenReturn(true);
        when(refreshTokenServiceMock.issueInitial(TEST_USER_ID, client, SCOPES)).thenReturn(TEST_REFRESH_TOKEN);
    }

    private void stubIssuance() {
        when(scopeValidatorMock.exceedsAllowedScopes(TEST_TENANT_ID, TEST_USER_ID, SCOPES)).thenReturn(false);
        when(issuerLookupMock.getIssuer(TEST_TENANT_ID)).thenReturn(TEST_ISSUER);
        when(tokenServiceMock.issueAccessJwt(any(TokenIssuanceContext.class), eq(TEST_CLIENT_ID), eq(SCOPES)))
                .thenReturn(TEST_ACCESS_TOKEN);
    }

    private void assertError(TokenInput request, TokenError expected) {
        var failure = assertThrows(TokenException.class, () -> service.exchange(request));
        assertEquals(expected.value(), failure.getErrorCode());
    }

    private void assertInvalidGrantBeforeConsumption(TokenInput request) {
        assertError(request, TokenError.INVALID_GRANT);
        verify(codeRepositoryMock, never()).markConsumedIfValid(any(), any());
        verifyNoInteractions(refreshTokenServiceMock, tokenServiceMock, issuerLookupMock, scopeValidatorMock);
        verify(transactionManagerMock).rollback(transactionStatusMock);
    }

    private static Stream<TokenInput> invalidRequests() {
        var missingFields = Stream.of(null, "", " ").flatMap(value -> Stream.of(
                createInputWithGrantType(value),
                createInputWithClientId(value),
                createInputWithCode(value),
                createInputWithRedirectUri(value),
                createInputWithCodeVerifier(value),
                createRefreshInputWithToken(value)));
        return Stream.concat(missingFields, Stream.of(null, createInputWithAuthenticationMethod(null)));
    }

    private static Stream<Instant> expiredTimes() {
        return Stream.of(TEST_NOW, TEST_NOW.minus(CODE_LIFETIME));
    }

    private static Stream<String> invalidVerifiers() {
        return Stream.of(VERIFIER_CHARACTER.repeat(SHORT_VERIFIER_LENGTH),
                VERIFIER_CHARACTER.repeat(LONG_VERIFIER_LENGTH), TEST_CODE_VERIFIER.replace('-', '+'),
                VERIFIER_CHARACTER.repeat(MIN_VERIFIER_LENGTH));
    }

    private static Stream<String> boundaryVerifiers() {
        return Stream.of(VERIFIER_CHARACTER.repeat(MIN_VERIFIER_LENGTH), VERIFIER_CHARACTER.repeat(MAX_VERIFIER_LENGTH));
    }
}
