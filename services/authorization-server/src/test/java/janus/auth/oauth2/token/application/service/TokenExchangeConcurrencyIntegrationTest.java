package janus.auth.oauth2.token.application.service;

import janus.auth.oauth2.client.application.port.out.ClientTenantLookup;
import janus.auth.oauth2.token.application.port.out.TenantAccessVerifier;
import janus.auth.jose.jwt.application.port.in.usecase.TokenServiceUseCase;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationCodeGrant;
import janus.auth.oauth2.authorization.application.service.UserScopeValidator;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.application.service.ClientTenantResolver;
import janus.auth.oauth2.common.type.CodeChallengeMethod;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.testhelper.OAuthPersistenceTestSupport;
import janus.auth.oauth2.token.application.port.out.TenantIssuerLookup;
import janus.auth.oauth2.token.application.port.usecase.RefreshTokenUseCase;
import janus.auth.oauth2.token.application.port.usecase.TokenExchangeUseCase;
import janus.auth.oauth2.token.application.port.usecase.model.TokenInput;
import janus.auth.oauth2.token.application.port.usecase.model.TokenOutput;
import janus.auth.oauth2.token.application.service.testhelper.TokenConcurrencyTestConfig;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.auth.oauth2.token.domain.exception.TokenException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod.NONE;
import static janus.auth.oauth2.testdata.OAuthPersistenceTestDataFactory.SCOPES;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CLIENT_ID;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CODE;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.createInputWithCode;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.createRefreshInputWithToken;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anySet;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Import(TokenConcurrencyTestConfig.class)
public class TokenExchangeConcurrencyIntegrationTest extends OAuthPersistenceTestSupport {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final String ACCESS_TOKEN = "concurrent-access-token";
    private static final String ISSUER = "https://authorization.example/tenant";
    private static final String CODE_CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";
    private static final String HASH_ALGORITHM = "SHA-256";
    private static final String BACKEND_QUERY = "SELECT pg_backend_pid()";
    private static final String BLOCKED_QUERY = "SELECT :blocker = ANY(pg_blocking_pids(:waiter))";
    private static final String BLOCKER_PARAMETER = "blocker";
    private static final String WAITER_PARAMETER = "waiter";
    private static final String FAMILY_COUNT_QUERY = "SELECT count(*) FROM refresh_token_family";
    private static final String TOKEN_COUNT_QUERY = "SELECT count(*) FROM refresh_token";
    private static final int NO_BACKEND = 0;
    private static final int ONE_SIGNAL = 1;
    private static final int ONE_ISSUANCE = 1;
    private static final long ONE_FAMILY = 1L;
    private static final long ORIGINAL_AND_REPLACEMENT = 2L;
    private static final long TIMEOUT_SECONDS = 15L;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration CODE_LIFETIME = Duration.ofMinutes(5);

    @Autowired
    private TokenExchangeUseCase exchange;
    @Autowired
    private RefreshTokenUseCase refresh;
    @MockitoBean
    private TokenClientAuthenticator authenticatorMock;
    @MockitoBean
    private ClientTenantResolver tenantResolverMock;
    @MockitoBean
    private TokenServiceUseCase tokenServiceMock;
    @MockitoBean
    private TenantIssuerLookup issuerLookupMock;
    @MockitoBean
    private UserScopeValidator scopeValidatorMock;
    @MockitoBean
    private ClientTenantLookup clientTenantLookupMock;
    @MockitoBean
    private TenantAccessVerifier tenantAccessVerifierMock;

    private RegisteredClient client;
    private CountDownLatch firstSigning;
    private CountDownLatch allowCommit;
    private CountDownLatch secondAuthenticated;
    private AtomicInteger firstBackend;
    private AtomicInteger secondBackend;

    @BeforeEach
    void setUpExchange() {
        client = RegisteredClient.builder().clientId(TEST_CLIENT_ID)
                .grantTypes(Set.of(GrantType.AUTHORIZATION_CODE, GrantType.REFRESH_TOKEN))
                .scopes(SCOPES).build();
        firstSigning = new CountDownLatch(ONE_SIGNAL);
        allowCommit = new CountDownLatch(ONE_SIGNAL);
        secondAuthenticated = new CountDownLatch(ONE_SIGNAL);
        firstBackend = new AtomicInteger(NO_BACKEND);
        secondBackend = new AtomicInteger(NO_BACKEND);
        when(tenantResolverMock.resolveClientTenant(TEST_CLIENT_ID)).thenReturn(TENANT_ID);
        when(authenticatorMock.authenticate(TEST_CLIENT_ID, null, NONE)).thenAnswer(_ -> {
            var backend = jdbc.sql(BACKEND_QUERY).query(Integer.class).single();
            if (!firstBackend.compareAndSet(NO_BACKEND, backend)) {
                secondBackend.set(backend);
                secondAuthenticated.countDown();
            }
            return client;
        });
        when(scopeValidatorMock.exceedsAllowedScopes(TENANT_ID, USER_ID, SCOPES)).thenReturn(false);
        when(issuerLookupMock.getIssuer(TENANT_ID)).thenReturn(ISSUER);
        when(tokenServiceMock.issueAccessJwt(any(), eq(TEST_CLIENT_ID), anySet())).thenAnswer(_ -> {
            firstSigning.countDown();
            assertTrue(allowCommit.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
            return ACCESS_TOKEN;
        });
    }

    @Test
    void testWhenSameCodeExchangedConcurrently_thenIssueTokensOnce() throws Exception {
        var input = createInputWithCode(TEST_CODE);
        var codeHash = hash(TEST_CODE);
        var grant = new AuthorizationCodeGrant(UUID.randomUUID(), codeHash, USER_ID, TEST_CLIENT_ID,
                URI.create(input.redirectUri()), SCOPES, CODE_CHALLENGE, CodeChallengeMethod.S256,
                Instant.now().plus(CODE_LIFETIME));
        inTenant(TENANT_ID, () -> {
            codes.save(grant);
            return null;
        });

        var issued = exchangeConcurrently(input);

        assertEquals(ACCESS_TOKEN, issued.accessToken());
        assertNotNull(issued.refreshToken());
        assertTrue(inTenant(TENANT_ID, () -> codes.findByCodeHash(codeHash)).isEmpty());
        assertEquals(Long.valueOf(ONE_FAMILY), jdbc.sql(FAMILY_COUNT_QUERY).query(Long.class).single());
        assertEquals(Long.valueOf(ONE_FAMILY), jdbc.sql(TOKEN_COUNT_QUERY).query(Long.class).single());
    }

    @Test
    void testWhenSameRefreshTokenExchangedConcurrently_thenCommitFamilyRevocation() throws Exception {
        var original = inTenant(TENANT_ID, () -> refresh.issueInitial(USER_ID, client, SCOPES));

        var issued = exchangeConcurrently(createRefreshInputWithToken(original));

        var originalToken = inTenant(TENANT_ID,
                () -> tokens.findByTokenHashForUpdate(hash(original)).orElseThrow());
        var replacement = inTenant(TENANT_ID,
                () -> tokens.findByTokenHashForUpdate(hash(issued.refreshToken())).orElseThrow());
        assertNotNull(originalToken.consumedAt());
        assertNotNull(originalToken.revokedAt());
        assertEquals(originalToken.familyId(), replacement.familyId());
        assertEquals(originalToken.revokedAt(), replacement.revokedAt());
        assertNull(replacement.consumedAt());
        assertEquals(Long.valueOf(ORIGINAL_AND_REPLACEMENT), jdbc.sql(TOKEN_COUNT_QUERY).query(Long.class).single());

        var input = createRefreshInputWithToken(issued.refreshToken());
        var rejection = assertThrows(TokenException.class,
                () -> exchange.exchange(input));

        assertEquals(TokenError.INVALID_GRANT.value(), rejection.getErrorCode());
        verify(tokenServiceMock, times(ONE_ISSUANCE)).issueAccessJwt(any(), eq(TEST_CLIENT_ID), anySet());
    }

    private TokenOutput exchangeConcurrently(TokenInput input) throws Exception {
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> exchange.exchange(input));
            try {
                assertTrue(firstSigning.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
                var second = executor.submit(() -> exchange.exchange(input));
                try {
                    assertTrue(secondAuthenticated.await(TIMEOUT_SECONDS, TimeUnit.SECONDS));
                    await().atMost(LOCK_WAIT_TIMEOUT).untilAsserted(() ->
                            assertTrue(jdbc.sql(BLOCKED_QUERY)
                                    .param(BLOCKER_PARAMETER, firstBackend.get())
                                    .param(WAITER_PARAMETER, secondBackend.get())
                                    .query(Boolean.class).single()));
                } finally {
                    allowCommit.countDown();
                }

                var output = first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                var failure = assertThrows(ExecutionException.class,
                        () -> second.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
                var rejection = assertInstanceOf(TokenException.class, failure.getCause());
                assertEquals(TokenError.INVALID_GRANT.value(), rejection.getErrorCode());
                verify(tokenServiceMock, times(ONE_ISSUANCE)).issueAccessJwt(any(), eq(TEST_CLIENT_ID), anySet());
                return output;
            } finally {
                allowCommit.countDown();
                executor.shutdownNow();
            }
        }
    }

    private static String hash(String token) {
        return HexFormat.of().formatHex(assertDoesNotThrow(() -> MessageDigest.getInstance(HASH_ALGORITHM))
                .digest(token.getBytes(StandardCharsets.UTF_8)));
    }
}
