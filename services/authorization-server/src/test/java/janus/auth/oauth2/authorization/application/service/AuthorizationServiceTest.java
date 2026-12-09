package janus.auth.oauth2.authorization.application.service;

import janus.auth.oauth2.authorization.application.mapper.AuthorizationMapper;
import janus.auth.oauth2.authorization.application.port.out.AuthorizationCodeRepository;
import janus.auth.oauth2.authorization.application.port.out.UserAuthorityLookup;
import janus.auth.oauth2.authorization.application.port.out.UserCredentialVerifier;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationCodeGrant;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationInput;
import janus.auth.oauth2.authorization.application.port.usecase.model.PendingAuthorization;
import janus.auth.oauth2.authorization.domain.exception.AuthorizationException;
import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.application.service.ClientTenantResolver;
import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.client.domain.type.ClientStatus;
import janus.auth.oauth2.client.domain.type.ClientType;
import janus.auth.oauth2.common.type.CodeChallengeMethod;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.common.type.ResponseType;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.security.authorization.JanusApiScope;
import janus.common.tenancy.TenantRole;
import janus.common.tenancy.UserAuthority;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.net.URI;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static janus.auth.oauth2.client.testdata.RegisteredClientTestDataFactory.TEST_CLIENT_SECRET_HASH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class AuthorizationServiceTest {

    private static final UUID TEST_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID TEST_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID TEST_ATTEMPT_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final UUID OTHER_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final URI TEST_REDIRECT_URI = URI.create("https://client.example.com/callback");
    private static final String TEST_CLIENT_ID = "test-client-id";
    private static final String TEST_STATE = "test-state";
    private static final String TEST_CODE_CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";
    private static final String EXTERNAL_SCOPE = "calendar:read";
    private static final String OTHER_EXTERNAL_SCOPE = "calendar:write";
    private static final String PUNCTUATED_SCOPE = "urn:example:read!#[x]~";
    private static final String SPACE = " ";
    private static final String TAB = "\t";
    private static final String NEWLINE = "\n";
    private static final String EM_SPACE = "\u2003";
    private static final String CHALLENGE_CHARACTER = "a";
    private static final int SHORT_CHALLENGE_LENGTH = 42;
    private static final int LONG_CHALLENGE_LENGTH = 44;
    private static final String INVALID_SCOPE_ERROR = "invalid_scope";
    private static final String INVALID_REQUEST_ERROR = "invalid_request";
    private static final String ACCESS_DENIED_ERROR = "access_denied";
    private static final String UNAUTHORIZED_CLIENT_ERROR = "unauthorized_client";
    private static final String UNSUPPORTED_RESPONSE_TYPE_ERROR = "unsupported_response_type";

    @Mock
    private RegisteredClientRepository clientRepositoryMock;
    @Mock
    private ClientTenantResolver clientTenantResolverMock;
    @Mock
    private UserCredentialVerifier credentialVerifierMock;
    @Mock
    private AuthorizationCodeRepository codeRepositoryMock;
    @Mock
    private UserAuthorityLookup authorityLookupMock;

    private AuthorizationService authorizationService;
    private AuthorizationInput validInput;
    private RegisteredClient.RegisteredClientBuilder clientBuilder;

    @BeforeEach
    void setUp() {
        var validator = new UserScopeValidator(authorityLookupMock, new UserScopePolicy());
        authorizationService = new AuthorizationService(clientRepositoryMock, clientTenantResolverMock,
                credentialVerifierMock, codeRepositoryMock, Mappers.getMapper(AuthorizationMapper.class), validator);
        validInput = new AuthorizationInput(ResponseType.CODE.value(), TEST_CLIENT_ID, TEST_REDIRECT_URI.toString(),
                JanusApiScope.USERS_READ.value(), TEST_STATE, TEST_CODE_CHALLENGE, CodeChallengeMethod.S256.value());
        clientBuilder = RegisteredClient.builder()
                .clientId(TEST_CLIENT_ID)
                .tenantId(TEST_TENANT_ID)
                .type(ClientType.PUBLIC)
                .authenticationMethod(ClientAuthenticationMethod.NONE)
                .status(ClientStatus.ACTIVE)
                .redirectUris(Set.of(TEST_REDIRECT_URI.toString()))
                .grantTypes(Set.of(GrantType.AUTHORIZATION_CODE))
                .responseTypes(Set.of(ResponseType.CODE))
                .scopes(Set.of(JanusApiScope.USERS_READ.value(), EXTERNAL_SCOPE, OTHER_EXTERNAL_SCOPE, PUNCTUATED_SCOPE));
    }

    @AfterEach
    void tearDown() {
        assertFalse(TenantContext.isBound());
    }

    @ParameterizedTest
    @MethodSource("tenantIds")
    void testWhenAuthorizationRequestValid_thenBindResolvedTenantAndReturnPendingAuthorization(UUID tenantId) {
        var client = clientBuilder.tenantId(tenantId).build();
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(tenantId);
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenAnswer(_ -> {
            assertEquals(tenantId, TenantContext.currentTenantId());
            return Optional.of(client);
        });

        var result = authorizationService.authorize(validInput);

        assertEquals(new PendingAuthorization(tenantId, TEST_CLIENT_ID, TEST_REDIRECT_URI,
                Set.of(JanusApiScope.USERS_READ.value()), TEST_CODE_CHALLENGE, CodeChallengeMethod.S256, TEST_STATE), result);
        verifyNoInteractions(credentialVerifierMock, authorityLookupMock, codeRepositoryMock);
    }

    @Test
    void testWhenAuthorizationRequestMissing_thenRejectBeforeClientLookup() {
        assertAuthorizationRejected(null, INVALID_REQUEST_ERROR, null);

        verifyNoInteractions(clientTenantResolverMock, clientRepositoryMock);
    }

    @Test
    void testWhenClientTenantCannotBeResolved_thenRejectWithoutRedirect() {
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID))
                .thenThrow(new InvalidRequestException("Invalid client_id"));

        assertAuthorizationRejected(validInput, INVALID_REQUEST_ERROR, null);

        verifyNoInteractions(clientRepositoryMock);
    }

    @Test
    void testWhenClientDisappearsAfterTenantLookup_thenRejectWithoutRedirect() {
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.empty());

        assertAuthorizationRejected(validInput, INVALID_REQUEST_ERROR, null);
    }

    @ParameterizedTest
    @MethodSource("invalidRedirects")
    void testWhenRedirectMissingOrNotExactlyRegistered_thenRejectWithoutRedirect(String redirectUri) {
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(clientBuilder.build()));
        var input = new AuthorizationInput(validInput.responseType(), TEST_CLIENT_ID, redirectUri,
                validInput.scope(), TEST_STATE, TEST_CODE_CHALLENGE, CodeChallengeMethod.S256.value());

        assertAuthorizationRejected(input, INVALID_REQUEST_ERROR, null);
    }

    @ParameterizedTest
    @ValueSource(strings = {"?code=existing", "?%73tate=existing"})
    void testWhenRegisteredRedirectContainsReservedResponseParameter_thenRejectWithoutRedirect(String query) {
        var redirectUri = TEST_REDIRECT_URI + query;
        var client = clientBuilder.redirectUris(Set.of(redirectUri)).build();
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(client));
        var input = new AuthorizationInput(validInput.responseType(), TEST_CLIENT_ID, redirectUri,
                validInput.scope(), TEST_STATE, TEST_CODE_CHALLENGE, CodeChallengeMethod.S256.value());

        assertAuthorizationRejected(input, INVALID_REQUEST_ERROR, null);
    }

    @Test
    void testWhenAnotherRegisteredRedirectSelected_thenPreserveItsQueryAndAllowMissingState() {
        var redirectUri = TEST_REDIRECT_URI + "?locale=en";
        var client = clientBuilder.redirectUris(Set.of(TEST_REDIRECT_URI.toString(), redirectUri)).build();
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(client));
        var input = new AuthorizationInput(validInput.responseType(), TEST_CLIENT_ID, redirectUri,
                validInput.scope(), null, TEST_CODE_CHALLENGE, CodeChallengeMethod.S256.value());

        var result = authorizationService.authorize(input);

        assertEquals(URI.create(redirectUri), result.redirectUri());
        assertNull(result.state());
        verifyNoInteractions(credentialVerifierMock, authorityLookupMock, codeRepositoryMock);
    }

    @Test
    void testWhenClientDisabled_thenReturnUnauthorizedClientWithValidatedRedirect() {
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID))
                .thenReturn(Optional.of(clientBuilder.status(ClientStatus.DISABLED).build()));

        assertAuthorizationRejected(validInput, UNAUTHORIZED_CLIENT_ERROR, TEST_REDIRECT_URI);
    }

    @Test
    void testWhenDisabledClientUsesUnregisteredRedirect_thenDoNotExposeRedirectInError() {
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID))
                .thenReturn(Optional.of(clientBuilder.status(ClientStatus.DISABLED).redirectUris(Set.of()).build()));

        assertAuthorizationRejected(validInput, INVALID_REQUEST_ERROR, null);
    }

    @ParameterizedTest
    @MethodSource("blankValues")
    void testWhenResponseTypeMissingOrBlank_thenReturnInvalidRequest(String responseType) {
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(clientBuilder.build()));
        var input = new AuthorizationInput(responseType, TEST_CLIENT_ID, validInput.redirectUri(),
                validInput.scope(), TEST_STATE, TEST_CODE_CHALLENGE, CodeChallengeMethod.S256.value());

        assertAuthorizationRejected(input, INVALID_REQUEST_ERROR, TEST_REDIRECT_URI);
    }

    @ParameterizedTest
    @ValueSource(strings = {"token", "CODE", "code token"})
    void testWhenResponseTypeUnsupported_thenReturnUnsupportedResponseType(String responseType) {
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(clientBuilder.build()));
        var input = new AuthorizationInput(responseType, TEST_CLIENT_ID, validInput.redirectUri(),
                validInput.scope(), TEST_STATE, TEST_CODE_CHALLENGE, CodeChallengeMethod.S256.value());

        assertAuthorizationRejected(input, UNSUPPORTED_RESPONSE_TYPE_ERROR, TEST_REDIRECT_URI);
    }

    @Test
    void testWhenClientOnlySupportsClientCredentials_thenRejectCodeResponseType() {
        var client = clientBuilder.type(ClientType.CONFIDENTIAL)
                .authenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .clientSecretHash(TEST_CLIENT_SECRET_HASH)
                .grantTypes(Set.of(GrantType.CLIENT_CREDENTIALS)).responseTypes(Set.of()).build();
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(client));

        assertAuthorizationRejected(validInput, UNAUTHORIZED_CLIENT_ERROR, TEST_REDIRECT_URI);
    }

    @ParameterizedTest
    @MethodSource("invalidChallenges")
    void testWhenS256ChallengeMalformed_thenReturnInvalidRequest(String challenge) {
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(clientBuilder.build()));
        var input = new AuthorizationInput(validInput.responseType(), TEST_CLIENT_ID, validInput.redirectUri(),
                validInput.scope(), TEST_STATE, challenge, CodeChallengeMethod.S256.value());

        assertAuthorizationRejected(input, INVALID_REQUEST_ERROR, TEST_REDIRECT_URI);
    }

    @ParameterizedTest
    @MethodSource("invalidChallengeMethods")
    void testWhenChallengeMethodNotS256_thenReturnInvalidRequest(String method) {
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(clientBuilder.build()));
        var input = new AuthorizationInput(validInput.responseType(), TEST_CLIENT_ID, validInput.redirectUri(),
                validInput.scope(), TEST_STATE, TEST_CODE_CHALLENGE, method);

        assertAuthorizationRejected(input, INVALID_REQUEST_ERROR, TEST_REDIRECT_URI);
    }

    @Test
    void testWhenChallengeUsesUnderscore_thenPreserveItUnchanged() {
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(clientBuilder.build()));
        var challenge = TEST_CODE_CHALLENGE.replace('-', '_');
        var input = new AuthorizationInput(validInput.responseType(), TEST_CLIENT_ID, validInput.redirectUri(),
                validInput.scope(), TEST_STATE, challenge, CodeChallengeMethod.S256.value());

        assertEquals(challenge, authorizationService.authorize(input).codeChallenge());
    }

    @ParameterizedTest
    @MethodSource("invalidScopes")
    void testWhenScopeMissingMalformedOrNotRegistered_thenReturnInvalidScope(String scope) {
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(clientBuilder.build()));
        var input = new AuthorizationInput(validInput.responseType(), TEST_CLIENT_ID, validInput.redirectUri(),
                scope, TEST_STATE, TEST_CODE_CHALLENGE, CodeChallengeMethod.S256.value());

        assertAuthorizationRejected(input, INVALID_SCOPE_ERROR, TEST_REDIRECT_URI);
    }

    @ParameterizedTest
    @MethodSource("validScopes")
    void testWhenRegisteredScopesRequested_thenReturnExactlyThoseScopes(String scope, Set<String> expectedScopes) {
        when(clientTenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(clientBuilder.build()));
        var input = new AuthorizationInput(validInput.responseType(), TEST_CLIENT_ID, validInput.redirectUri(),
                scope, TEST_STATE, TEST_CODE_CHALLENGE, CodeChallengeMethod.S256.value());

        assertEquals(expectedScopes, authorizationService.authorize(input).requestedScopes());
        verifyNoInteractions(credentialVerifierMock, authorityLookupMock, codeRepositoryMock);
    }

    @ParameterizedTest
    @MethodSource("permittedAuthorizations")
    void testWhenConsentApprovedForPermittedScopes_thenSaveThoseScopesInRequestedTenant(
            UserAuthority authority, Set<String> scopes) {
        var pending = new PendingAuthorization(TEST_TENANT_ID, TEST_CLIENT_ID, TEST_REDIRECT_URI, scopes,
                TEST_CODE_CHALLENGE, CodeChallengeMethod.S256, TEST_STATE);
        when(authorityLookupMock.find(TEST_TENANT_ID, TEST_USER_ID)).thenReturn(Optional.of(authority));
        doAnswer(_ -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            return null;
        }).when(codeRepositoryMock).save(any(AuthorizationCodeGrant.class));

        var output = authorizationService.completeAuthorization(TEST_ATTEMPT_ID, pending, TEST_USER_ID, true);

        var grantCaptor = ArgumentCaptor.forClass(AuthorizationCodeGrant.class);
        verify(codeRepositoryMock).save(grantCaptor.capture());
        var grant = grantCaptor.getValue();
        assertEquals(scopes, grant.scopes());
        assertEquals(TEST_USER_ID, grant.userId());
        assertEquals(TEST_ATTEMPT_ID, grant.attemptId());
        assertEquals(TEST_CLIENT_ID, grant.clientId());
        assertEquals(TEST_REDIRECT_URI, grant.redirectUri());
        assertEquals(TEST_CODE_CHALLENGE, grant.codeChallenge());
        assertEquals(CodeChallengeMethod.S256, grant.codeChallengeMethod());
        assertEquals(TEST_REDIRECT_URI, output.validatedRedirectUri());
        assertEquals(TEST_STATE, output.state());
        assertNotNull(output.code());
        assertFalse(output.code().isBlank());
        verifyNoInteractions(clientRepositoryMock, clientTenantResolverMock, credentialVerifierMock);
    }

    @Test
    void testWhenUserConsentsToUnauthorizedScope_thenRejectWithoutIssuingCode() {
        var pending = new PendingAuthorization(TEST_TENANT_ID, TEST_CLIENT_ID, TEST_REDIRECT_URI,
                Set.of(JanusApiScope.USERS_READ.value(), JanusApiScope.PASSWORDS_RESET.value()),
                TEST_CODE_CHALLENGE, CodeChallengeMethod.S256, TEST_STATE);
        var authority = new UserAuthority(Optional.of(TenantRole.MEMBER), false, false);
        when(authorityLookupMock.find(TEST_TENANT_ID, TEST_USER_ID)).thenReturn(Optional.of(authority));

        var failure = assertThrows(AuthorizationException.class, () -> authorizationService.completeAuthorization(
                TEST_ATTEMPT_ID, pending, TEST_USER_ID, true));

        assertEquals(INVALID_SCOPE_ERROR, failure.getErrorCode());
        assertEquals(TEST_REDIRECT_URI, failure.getValidatedRedirectUri());
        assertEquals(TEST_STATE, failure.getState());
        verifyNoInteractions(codeRepositoryMock);
    }

    @Test
    void testWhenTenantRemovedBeforeConsent_thenReturnInvalidRequestWithoutIssuingCode() {
        var pending = new PendingAuthorization(TEST_TENANT_ID, TEST_CLIENT_ID, TEST_REDIRECT_URI,
                Set.of(JanusApiScope.USERS_READ.value()), TEST_CODE_CHALLENGE, CodeChallengeMethod.S256, TEST_STATE);
        when(authorityLookupMock.find(TEST_TENANT_ID, TEST_USER_ID)).thenReturn(Optional.empty());

        var failure = assertThrows(AuthorizationException.class, () -> authorizationService.completeAuthorization(
                TEST_ATTEMPT_ID, pending, TEST_USER_ID, true));

        assertEquals(INVALID_REQUEST_ERROR, failure.getErrorCode());
        assertEquals(TEST_REDIRECT_URI, failure.getValidatedRedirectUri());
        assertEquals(TEST_STATE, failure.getState());
        verifyNoInteractions(codeRepositoryMock);
    }

    @Test
    void testWhenAuthorityLookupFails_thenDoNotIssueCode() {
        var pending = new PendingAuthorization(TEST_TENANT_ID, TEST_CLIENT_ID, TEST_REDIRECT_URI,
                Set.of(JanusApiScope.USERS_READ.value()), TEST_CODE_CHALLENGE, CodeChallengeMethod.S256, TEST_STATE);
        var failure = new InvalidServiceResponseException("Tenancy service is unavailable");
        when(authorityLookupMock.find(TEST_TENANT_ID, TEST_USER_ID)).thenThrow(failure);

        var result = assertThrows(InvalidServiceResponseException.class, () -> authorizationService.completeAuthorization(
                TEST_ATTEMPT_ID, pending, TEST_USER_ID, true));

        assertSame(failure, result);
        verifyNoInteractions(codeRepositoryMock);
    }

    @Test
    void testWhenConsentDenied_thenSkipAuthorityLookupAndCodeIssuance() {
        var pending = new PendingAuthorization(TEST_TENANT_ID, TEST_CLIENT_ID, TEST_REDIRECT_URI,
                Set.of(JanusApiScope.PASSWORDS_RESET.value()), TEST_CODE_CHALLENGE, CodeChallengeMethod.S256, TEST_STATE);

        var failure = assertThrows(AuthorizationException.class, () -> authorizationService.completeAuthorization(
                TEST_ATTEMPT_ID, pending, TEST_USER_ID, false));

        assertEquals(ACCESS_DENIED_ERROR, failure.getErrorCode());
        assertEquals(TEST_REDIRECT_URI, failure.getValidatedRedirectUri());
        assertEquals(TEST_STATE, failure.getState());
        verifyNoInteractions(authorityLookupMock, codeRepositoryMock);
    }

    @Test
    void testWhenAuthenticatedUserMissing_thenSkipAuthorityLookupAndCodeIssuance() {
        var pending = new PendingAuthorization(TEST_TENANT_ID, TEST_CLIENT_ID, TEST_REDIRECT_URI,
                Set.of(JanusApiScope.USERS_READ.value()), TEST_CODE_CHALLENGE, CodeChallengeMethod.S256, TEST_STATE);

        assertThrows(InvalidRequestException.class, () -> authorizationService.completeAuthorization(
                TEST_ATTEMPT_ID, pending, null, true));

        verifyNoInteractions(authorityLookupMock, codeRepositoryMock);
    }

    private void assertAuthorizationRejected(AuthorizationInput input, String errorCode, URI redirectUri) {
        var failure = assertThrows(AuthorizationException.class, () -> authorizationService.authorize(input));

        assertEquals(errorCode, failure.getErrorCode());
        assertEquals(redirectUri, failure.getValidatedRedirectUri());
        assertEquals(redirectUri == null ? null : input.state(), failure.getState());
        verifyNoInteractions(credentialVerifierMock, authorityLookupMock, codeRepositoryMock);
    }

    private static Stream<UUID> tenantIds() {
        return Stream.of(TEST_TENANT_ID, OTHER_TENANT_ID);
    }

    private static Stream<String> blankValues() {
        return Stream.of(null, "", SPACE, TAB, NEWLINE, EM_SPACE);
    }

    private static Stream<String> invalidRedirects() {
        return Stream.concat(blankValues(), Stream.of(
                "https://attacker.example.com/callback",
                TEST_REDIRECT_URI + "/",
                TEST_REDIRECT_URI + "?extra=value",
                "https://client.example.com:443/callback",
                "https://client.example.com/call%62ack"));
    }

    private static Stream<String> invalidChallenges() {
        return Stream.concat(blankValues(), Stream.of(
                CHALLENGE_CHARACTER.repeat(SHORT_CHALLENGE_LENGTH),
                CHALLENGE_CHARACTER.repeat(LONG_CHALLENGE_LENGTH),
                TEST_CODE_CHALLENGE.replace('-', '+'),
                TEST_CODE_CHALLENGE.replace('-', '/'),
                TEST_CODE_CHALLENGE.replace('-', '='),
                TEST_CODE_CHALLENGE.replace('-', '.')));
    }

    private static Stream<String> invalidChallengeMethods() {
        return Stream.concat(blankValues(), Stream.of("plain", "s256", "S512", SPACE + CodeChallengeMethod.S256.value()));
    }

    private static Stream<String> invalidScopes() {
        var scope = JanusApiScope.USERS_READ.value();
        return Stream.concat(blankValues(), Stream.of(
                SPACE + scope, scope + SPACE,
                scope + SPACE + SPACE + EXTERNAL_SCOPE,
                scope + TAB + EXTERNAL_SCOPE,
                scope + NEWLINE + EXTERNAL_SCOPE,
                scope + EM_SPACE + EXTERNAL_SCOPE,
                scope + "\"", scope + "\\", "café:read",
                scope + SPACE + "unknown:read", "USERS:READ"));
    }

    private static Stream<Arguments> validScopes() {
        var userScope = JanusApiScope.USERS_READ.value();
        return Stream.of(
                Arguments.of(EXTERNAL_SCOPE, Set.of(EXTERNAL_SCOPE)),
                Arguments.of(userScope + SPACE + EXTERNAL_SCOPE, Set.of(userScope, EXTERNAL_SCOPE)),
                Arguments.of(userScope + SPACE + userScope, Set.of(userScope)),
                Arguments.of(PUNCTUATED_SCOPE, Set.of(PUNCTUATED_SCOPE)));
    }

    private static Stream<Arguments> permittedAuthorizations() {
        return Stream.of(
                Arguments.of(new UserAuthority(Optional.of(TenantRole.MEMBER), false, false),
                        Set.of(JanusApiScope.USERS_READ.value(), EXTERNAL_SCOPE)),
                Arguments.of(new UserAuthority(Optional.of(TenantRole.OWNER), false, false),
                        Set.of(JanusApiScope.PASSWORDS_RESET.value(), JanusApiScope.CLIENTS_WRITE.value())),
                Arguments.of(new UserAuthority(Optional.empty(), false, true),
                        Set.of(JanusApiScope.ORGANIZATIONS_CREATE.value())));
    }
}
