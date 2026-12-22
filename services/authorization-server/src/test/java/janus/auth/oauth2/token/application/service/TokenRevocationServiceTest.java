package janus.auth.oauth2.token.application.service;

import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.application.service.ClientTenantResolver;
import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.token.application.port.usecase.RefreshTokenUseCase;
import janus.auth.oauth2.token.application.port.usecase.model.TokenRevocationInput;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.auth.oauth2.token.domain.exception.TokenException;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import java.util.UUID;
import java.util.stream.Stream;

import static janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod.NONE;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CLIENT_ID;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CLIENT_SECRET;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_REFRESH_TOKEN;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.createRevocationInputWithAuthenticationMethod;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.createRevocationInputWithClientId;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.createRevocationInputWithToken;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class TokenRevocationServiceTest {

    private static final UUID TEST_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final int TRANSACTION_DEFINITION_ARGUMENT_INDEX = 0;
    private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid client credentials";

    @Mock
    private TokenClientAuthenticator authenticatorMock;
    @Mock
    private ClientTenantResolver tenantResolverMock;
    @Mock
    private RefreshTokenUseCase refreshTokenServiceMock;
    @Mock
    private PlatformTransactionManager transactionManagerMock;
    @Mock
    private TransactionStatus transactionStatusMock;

    private TokenRevocationService service;
    private RegisteredClient client;

    @BeforeEach
    void setUp() {
        service = new TokenRevocationService(authenticatorMock, tenantResolverMock,
                refreshTokenServiceMock, transactionManagerMock);
        client = RegisteredClient.builder().clientId(TEST_CLIENT_ID).build();
    }

    @AfterEach
    void tearDown() {
        assertFalse(TenantContext.isBound());
    }

    @ParameterizedTest
    @EnumSource(ClientAuthenticationMethod.class)
    void testWhenClientAuthenticated_thenRevokeInSelectedTenantAndCommit(ClientAuthenticationMethod method) {
        var secret = method == NONE ? null : TEST_CLIENT_SECRET;
        var input = new TokenRevocationInput(TEST_REFRESH_TOKEN, null, TEST_CLIENT_ID, secret, method);
        stubTransaction();
        when(authenticatorMock.authenticate(TEST_CLIENT_ID, secret, method)).thenReturn(client);

        service.revoke(input);

        var order = inOrder(authenticatorMock, refreshTokenServiceMock, transactionManagerMock);
        order.verify(authenticatorMock).authenticate(TEST_CLIENT_ID, secret, method);
        order.verify(refreshTokenServiceMock).revoke(TEST_REFRESH_TOKEN, client);
        order.verify(transactionManagerMock).commit(transactionStatusMock);
        verify(transactionManagerMock, never()).rollback(any());
    }

    @ParameterizedTest
    @MethodSource("tokenHints")
    void testWhenTokenHintMissingMisleadingOrUnknown_thenStillAttemptRefreshRevocation(String hint) {
        var input = new TokenRevocationInput(TEST_REFRESH_TOKEN, hint, TEST_CLIENT_ID, null, NONE);
        stubTransaction();
        when(authenticatorMock.authenticate(TEST_CLIENT_ID, null, NONE)).thenReturn(client);

        service.revoke(input);

        verify(refreshTokenServiceMock).revoke(TEST_REFRESH_TOKEN, client);
        verify(transactionManagerMock).commit(transactionStatusMock);
    }

    @ParameterizedTest
    @MethodSource("invalidRequests")
    void testWhenRequiredFieldMissing_thenRejectBeforeTenantLookupOrTransaction(TokenRevocationInput input) {
        assertError(input, TokenError.INVALID_REQUEST);

        verifyNoInteractions(tenantResolverMock, transactionManagerMock, authenticatorMock, refreshTokenServiceMock);
    }

    @Test
    void testWhenClientTenantCannotBeResolved_thenRejectBeforeTransaction() {
        when(tenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenThrow(new InvalidRequestException("Unknown client"));

        assertError(createRevocationInputWithToken(TEST_REFRESH_TOKEN), TokenError.INVALID_CLIENT);

        verifyNoInteractions(transactionManagerMock, authenticatorMock, refreshTokenServiceMock);
    }

    @Test
    void testWhenAuthenticationFails_thenRollbackWithoutTokenLookup() {
        stubTransaction();
        when(authenticatorMock.authenticate(TEST_CLIENT_ID, null, NONE))
                .thenThrow(new TokenException(TokenError.INVALID_CLIENT, INVALID_CREDENTIALS_MESSAGE));

        assertError(createRevocationInputWithToken(TEST_REFRESH_TOKEN), TokenError.INVALID_CLIENT);

        verifyNoInteractions(refreshTokenServiceMock);
        verify(transactionManagerMock).rollback(transactionStatusMock);
    }

    @Test
    void testWhenAccessJwtSubmitted_thenRejectUnsupportedTypeWithoutRefreshLookup() {
        stubTransaction();
        when(authenticatorMock.authenticate(TEST_CLIENT_ID, null, NONE)).thenReturn(client);

        assertError(createRevocationInputWithToken("header.payload.signature"), TokenError.UNSUPPORTED_TOKEN_TYPE);

        verifyNoInteractions(refreshTokenServiceMock);
        verify(transactionManagerMock).rollback(transactionStatusMock);
    }

    @Test
    void testWhenTokenBelongsToAnotherClient_thenPropagateInvalidClientAndRollback() {
        stubTransaction();
        when(authenticatorMock.authenticate(TEST_CLIENT_ID, null, NONE)).thenReturn(client);
        doThrow(new TokenException(TokenError.INVALID_CLIENT, "Token does not belong to the client"))
                .when(refreshTokenServiceMock).revoke(TEST_REFRESH_TOKEN, client);

        assertError(createRevocationInputWithToken(TEST_REFRESH_TOKEN), TokenError.INVALID_CLIENT);

        verify(transactionManagerMock).rollback(transactionStatusMock);
        verify(transactionManagerMock, never()).commit(any());
    }

    @Test
    void testWhenRevocationStorageFails_thenPropagateFailureAndRollback() {
        stubTransaction();
        when(authenticatorMock.authenticate(TEST_CLIENT_ID, null, NONE)).thenReturn(client);
        var failure = new IllegalStateException("Refresh token storage unavailable");
        doThrow(failure).when(refreshTokenServiceMock).revoke(TEST_REFRESH_TOKEN, client);

        var input = createRevocationInputWithToken(TEST_REFRESH_TOKEN);
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> service.revoke(input)));

        verify(transactionManagerMock).rollback(transactionStatusMock);
        verify(transactionManagerMock, never()).commit(any());
    }

    private void stubTransaction() {
        when(tenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TEST_TENANT_ID);
        when(transactionManagerMock.getTransaction(any(TransactionDefinition.class))).thenAnswer(invocation -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            TransactionDefinition definition = invocation.getArgument(TRANSACTION_DEFINITION_ARGUMENT_INDEX);
            assertEquals(TransactionDefinition.PROPAGATION_REQUIRES_NEW, definition.getPropagationBehavior());
            return transactionStatusMock;
        });
    }

    private void assertError(TokenRevocationInput input, TokenError error) {
        var failure = assertThrows(TokenException.class, () -> service.revoke(input));
        assertEquals(error.value(), failure.getErrorCode());
    }

    private static Stream<String> tokenHints() {
        return Stream.of(null, "", "refresh_token", "access_token", "unrecognized-hint");
    }

    private static Stream<TokenRevocationInput> invalidRequests() {
        var missingFields = Stream.of(null, "", " ").flatMap(value -> Stream.of(
                createRevocationInputWithToken(value), createRevocationInputWithClientId(value)));
        return Stream.concat(missingFields, Stream.of(null, createRevocationInputWithAuthenticationMethod(null)));
    }
}
