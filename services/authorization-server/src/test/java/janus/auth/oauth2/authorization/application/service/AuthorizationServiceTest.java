package janus.auth.oauth2.authorization.application.service;

import janus.auth.oauth2.authorization.application.mapper.AuthorizationMapper;
import janus.auth.oauth2.authorization.application.port.out.AuthorizationCodeRepository;
import janus.auth.oauth2.authorization.application.port.out.UserAuthorityLookup;
import janus.auth.oauth2.authorization.application.port.out.UserCredentialVerifier;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationCodeGrant;
import janus.auth.oauth2.authorization.application.port.usecase.model.PendingAuthorization;
import janus.auth.oauth2.authorization.domain.exception.AuthorizationException;
import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.service.ClientTenantResolver;
import janus.auth.oauth2.common.type.CodeChallengeMethod;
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
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.net.URI;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
    private static final URI TEST_REDIRECT_URI = URI.create("https://client.example.com/callback");
    private static final String TEST_CLIENT_ID = "test-client-id";
    private static final String TEST_STATE = "test-state";
    private static final String TEST_CODE_CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";
    private static final String EXTERNAL_SCOPE = "calendar:read";
    private static final String INVALID_SCOPE_ERROR = "invalid_scope";
    private static final String INVALID_REQUEST_ERROR = "invalid_request";
    private static final String ACCESS_DENIED_ERROR = "access_denied";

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

    @BeforeEach
    void setUp() {
        var validator = new UserScopeValidator(authorityLookupMock, new UserScopePolicy());
        authorizationService = new AuthorizationService(clientRepositoryMock, clientTenantResolverMock,
                credentialVerifierMock, codeRepositoryMock, Mappers.getMapper(AuthorizationMapper.class), validator);
    }

    @AfterEach
    void tearDown() {
        assertFalse(TenantContext.isBound());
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
