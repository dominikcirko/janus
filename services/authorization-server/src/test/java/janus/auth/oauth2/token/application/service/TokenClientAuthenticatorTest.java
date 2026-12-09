package janus.auth.oauth2.token.application.service;

import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.client.domain.type.ClientStatus;
import janus.auth.oauth2.client.domain.type.ClientType;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.auth.oauth2.token.domain.exception.TokenException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;
import java.util.stream.Stream;

import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CLIENT_ID;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CLIENT_SECRET;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CLIENT_SECRET_HASH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class TokenClientAuthenticatorTest {

    private static final Instant TEST_NOW = Instant.parse("2026-12-09T00:00:00Z");
    private static final long EXPIRY_OFFSET_SECONDS = 1;
    private static final String INVALID_CREDENTIALS_MESSAGE = "Invalid client credentials";

    @Mock
    private RegisteredClientRepository clientRepositoryMock;
    @Mock
    private PasswordEncoder passwordEncoderMock;

    private TokenClientAuthenticator authenticator;
    private RegisteredClient.RegisteredClientBuilder clientBuilder;

    @BeforeEach
    void setUp() {
        authenticator = new TokenClientAuthenticator(clientRepositoryMock, passwordEncoderMock);
        clientBuilder = RegisteredClient.builder().clientId(TEST_CLIENT_ID).status(ClientStatus.ACTIVE)
                .type(ClientType.CONFIDENTIAL).authenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .clientSecretHash(TEST_CLIENT_SECRET_HASH);
    }

    @Test
    void testWhenPublicClientUsesNoSecret_thenAuthenticateWithoutPasswordVerification() {
        var client = clientBuilder.type(ClientType.PUBLIC).authenticationMethod(ClientAuthenticationMethod.NONE)
                .clientSecretHash(null).build();
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(client));

        assertSame(client, authenticator.authenticate(TEST_CLIENT_ID, null, ClientAuthenticationMethod.NONE));

        verifyNoInteractions(passwordEncoderMock);
    }

    @ParameterizedTest
    @MethodSource("validExpiries")
    void testWhenBasicSecretMatchesAndNotExpired_thenAuthenticateClient(Instant expiry) {
        var client = clientBuilder.clientSecretExpiresAt(expiry).build();
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(client));
        when(passwordEncoderMock.matches(TEST_CLIENT_SECRET, TEST_CLIENT_SECRET_HASH)).thenReturn(true);

        try (var clock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
            clock.when(Instant::now).thenReturn(TEST_NOW);

            assertSame(client, authenticator.authenticate(TEST_CLIENT_ID, TEST_CLIENT_SECRET,
                    ClientAuthenticationMethod.CLIENT_SECRET_BASIC));
        }

        verify(passwordEncoderMock).matches(TEST_CLIENT_SECRET, TEST_CLIENT_SECRET_HASH);
    }

    @Test
    void testWhenClientUnknown_thenRejectBeforePasswordVerification() {
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.empty());

        assertInvalidClient(TEST_CLIENT_SECRET, ClientAuthenticationMethod.CLIENT_SECRET_BASIC);

        verifyNoInteractions(passwordEncoderMock);
    }

    @Test
    void testWhenBasicClientUsesNone_thenRejectBeforePasswordVerification() {
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(clientBuilder.build()));

        assertInvalidClient(null, ClientAuthenticationMethod.NONE);

        verifyNoInteractions(passwordEncoderMock);
    }

    @Test
    void testWhenPublicClientUsesBasic_thenRejectBeforePasswordVerification() {
        var client = clientBuilder.type(ClientType.PUBLIC).authenticationMethod(ClientAuthenticationMethod.NONE)
                .clientSecretHash(null).build();
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(client));

        assertInvalidClient(TEST_CLIENT_SECRET, ClientAuthenticationMethod.CLIENT_SECRET_BASIC);

        verifyNoInteractions(passwordEncoderMock);
    }

    @Test
    void testWhenNoneAuthenticationIncludesSecret_thenRejectCredentials() {
        var client = clientBuilder.type(ClientType.PUBLIC).authenticationMethod(ClientAuthenticationMethod.NONE)
                .clientSecretHash(null).build();
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(client));

        assertInvalidClient(TEST_CLIENT_SECRET, ClientAuthenticationMethod.NONE);

        verifyNoInteractions(passwordEncoderMock);
    }

    @Test
    void testWhenConfidentialClientConfiguredWithNone_thenRejectCredentials() {
        var client = clientBuilder.authenticationMethod(ClientAuthenticationMethod.NONE).build();
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(client));

        assertInvalidClient(null, ClientAuthenticationMethod.NONE);

        verifyNoInteractions(passwordEncoderMock);
    }

    @Test
    void testWhenBasicSecretMissing_thenRejectBeforePasswordVerification() {
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(clientBuilder.build()));

        assertInvalidClient(null, ClientAuthenticationMethod.CLIENT_SECRET_BASIC);

        verifyNoInteractions(passwordEncoderMock);
    }

    @Test
    void testWhenStoredSecretHashMissing_thenRejectBeforePasswordVerification() {
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID))
                .thenReturn(Optional.of(clientBuilder.clientSecretHash(null).build()));

        assertInvalidClient(TEST_CLIENT_SECRET, ClientAuthenticationMethod.CLIENT_SECRET_BASIC);

        verifyNoInteractions(passwordEncoderMock);
    }

    @ParameterizedTest
    @MethodSource("expiredSecrets")
    void testWhenSecretExpiredIncludingExactExpiry_thenRejectBeforePasswordVerification(Instant expiry) {
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID))
                .thenReturn(Optional.of(clientBuilder.clientSecretExpiresAt(expiry).build()));

        try (var clock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
            clock.when(Instant::now).thenReturn(TEST_NOW);

            assertInvalidClient(TEST_CLIENT_SECRET, ClientAuthenticationMethod.CLIENT_SECRET_BASIC);
        }

        verifyNoInteractions(passwordEncoderMock);
    }

    @Test
    void testWhenSecretDoesNotMatch_thenRejectCredentials() {
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID)).thenReturn(Optional.of(clientBuilder.build()));
        when(passwordEncoderMock.matches(TEST_CLIENT_SECRET, TEST_CLIENT_SECRET_HASH)).thenReturn(false);

        assertInvalidClient(TEST_CLIENT_SECRET, ClientAuthenticationMethod.CLIENT_SECRET_BASIC);
    }

    @Test
    void testWhenDisabledClientCredentialsCorrect_thenReturnUnauthorizedClient() {
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID))
                .thenReturn(Optional.of(clientBuilder.status(ClientStatus.DISABLED).build()));
        when(passwordEncoderMock.matches(TEST_CLIENT_SECRET, TEST_CLIENT_SECRET_HASH)).thenReturn(true);

        var failure = assertThrows(TokenException.class, () -> authenticator.authenticate(TEST_CLIENT_ID,
                TEST_CLIENT_SECRET, ClientAuthenticationMethod.CLIENT_SECRET_BASIC));

        assertEquals(TokenError.UNAUTHORIZED_CLIENT.value(), failure.getErrorCode());
    }

    @Test
    void testWhenDisabledClientCredentialsIncorrect_thenReturnInvalidClientWithoutDisclosingStatus() {
        when(clientRepositoryMock.findByClientId(TEST_CLIENT_ID))
                .thenReturn(Optional.of(clientBuilder.status(ClientStatus.DISABLED).build()));
        when(passwordEncoderMock.matches(TEST_CLIENT_SECRET, TEST_CLIENT_SECRET_HASH)).thenReturn(false);

        assertInvalidClient(TEST_CLIENT_SECRET, ClientAuthenticationMethod.CLIENT_SECRET_BASIC);
    }

    private void assertInvalidClient(String secret, ClientAuthenticationMethod method) {
        var failure = assertThrows(TokenException.class, () -> authenticator.authenticate(TEST_CLIENT_ID, secret, method));

        assertEquals(TokenError.INVALID_CLIENT.value(), failure.getErrorCode());
        assertEquals(INVALID_CREDENTIALS_MESSAGE, failure.getMessage());
    }

    private static Stream<Instant> validExpiries() {
        return Stream.of(null, TEST_NOW.plusSeconds(EXPIRY_OFFSET_SECONDS));
    }

    private static Stream<Instant> expiredSecrets() {
        return Stream.of(TEST_NOW.minusSeconds(EXPIRY_OFFSET_SECONDS), TEST_NOW);
    }
}
