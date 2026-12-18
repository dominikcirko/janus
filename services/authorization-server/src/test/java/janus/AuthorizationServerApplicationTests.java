package janus;

import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jwt.SignedJWT;
import janus.auth.AuthorizationServerApplication;
import janus.auth.jose.jwk.adapter.in.web.JwksController;
import janus.auth.oauth2.authorization.adapter.in.web.AuthorizationConsentController;
import janus.auth.oauth2.authorization.adapter.in.web.AuthorizationController;
import janus.auth.oauth2.authorization.adapter.in.web.AuthorizationLoginController;
import janus.auth.oauth2.authorization.adapter.in.web.AuthorizationLogoutController;
import janus.auth.oauth2.authorization.adapter.in.web.dto.AuthorizationConsentRequest;
import janus.auth.oauth2.authorization.adapter.in.web.dto.AuthorizationLoginRequest;
import janus.auth.oauth2.authorization.adapter.in.web.dto.PendingAuthorizationResponse;
import janus.auth.oauth2.client.adapter.in.web.RegisteredClientController;
import janus.auth.oauth2.client.adapter.in.web.dto.RegisteredClientResponse;
import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.client.domain.type.ClientStatus;
import janus.auth.oauth2.client.domain.type.ClientType;
import janus.auth.oauth2.common.type.CodeChallengeMethod;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.common.type.ResponseType;
import janus.auth.oauth2.token.adapter.in.web.TokenController;
import janus.auth.oauth2.token.adapter.in.web.TokenRevocationController;
import janus.auth.oauth2.token.adapter.in.web.dto.TokenResponse;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.common.TenantContext;
import janus.messaging.events.publisher.EventPublisher;
import janus.common.security.authorization.JanusApiScope;
import janus.testhelper.OAuthApplicationTestConfig;
import janus.testhelper.OAuthServiceStub;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.AutoClose;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.util.UriComponentsBuilder;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static janus.auth.oauth2.client.testdata.RegisteredClientTestDataFactory.createValidRegisteredClientRequest;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CODE_VERIFIER;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_REDIRECT_URI;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.basicAuthorization;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@SpringBootTest(classes = AuthorizationServerApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(OAuthApplicationTestConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Testcontainers
public class AuthorizationServerApplicationTests {

    @Container
    private static final GenericContainer<?> REDIS = new GenericContainer<>(
            DockerImageName.parse(OAuthApplicationTestConfig.REDIS_IMAGE))
            .withExposedPorts(OAuthApplicationTestConfig.REDIS_PORT);
    @TempDir
    private static Path signingDirectory;
    @AutoClose
    private static OAuthServiceStub serviceStub;

    private static final String LOOPBACK_BASE = "http://127.0.0.1:";
    private static final String CLIENT_NAME = "OAuth flow client";
    private static final String CLIENT_SECRET = "oauth-flow-client-secret";
    private static final String EMAIL = "oauth-user@example.test";
    private static final String PASSWORD = "oauth-user-password";
    private static final String ISSUER = "https://authorization.example/tenant";
    private static final String STATE = "return to profile & details";
    private static final String CODE_CHALLENGE = "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM";
    private static final String WRONG_VERIFIER = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String SESSION_COOKIE = "JANUS_AUTHORIZATION_SESSION";
    private static final String SESSION_PATH = "/oauth2";
    private static final String SAME_SITE_LAX = "lax";
    private static final String NO_STORE = "no-store";
    private static final String BEARER = "Bearer";
    private static final String API_VERSION = "1";
    private static final String VERSION_VARIABLE = "{version}";
    private static final String GRANT_TYPE = "grant_type";
    private static final String CLIENT_ID = "client_id";
    private static final String RESPONSE_TYPE = "response_type";
    private static final String REDIRECT_URI = "redirect_uri";
    private static final String CODE = "code";
    private static final String CODE_VERIFIER = "code_verifier";
    private static final String CODE_CHALLENGE_PARAMETER = "code_challenge";
    private static final String CODE_CHALLENGE_METHOD = "code_challenge_method";
    private static final String SCOPE = "scope";
    private static final String STATE_PARAMETER = "state";
    private static final String ERROR = "error";
    private static final String ACCESS_DENIED_CODE = "access_denied";
    private static final String ERROR_PATH = "$.error";
    private static final String REFRESH_TOKEN = "refresh_token";
    private static final String TOKEN = "token";
    private static final String TENANT_CLAIM = "tenant_id";
    private static final String SPACE = " ";
    private static final String CODE_COUNT_QUERY = "SELECT count(*) FROM authorization_code WHERE client_id = :clientId";
    private static final String CLIENT_ID_PARAMETER = "clientId";
    private static final String CLIENT_TENANT_QUERY = "SELECT tenant_id FROM registered_client WHERE client_id = :clientId";
    private static final long NO_CODES = 0L;
    private static final int NO_CREDENTIAL_CALLS = 0;
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);
    private static final Duration ACCESS_LIFETIME = Duration.ofMinutes(10);
    private static final Set<String> SCOPES = Set.of(JanusApiScope.USERS_READ.value(), JanusApiScope.CLIENTS_WRITE.value());

    @LocalServerPort
    private int port;
    @Autowired
    private RegisteredClientRepository clients;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private JdbcClient jdbc;
    @MockitoBean
    private EventPublisher eventPublisherMock;

    private HttpClient transport;
    private RestTestClient http;
    private UUID tenantId;
    private UUID userId;
    private RegisteredClient client;
    private PendingAuthorizationResponse pending;
    private ResponseCookie sessionCookie;
    private String csrf;

    @BeforeAll
    static void startServiceStub() throws IOException {
        serviceStub = new OAuthServiceStub();
    }

    @DynamicPropertySource
    static void applicationProperties(DynamicPropertyRegistry registry) {
        // Servlet filters bind their settings before bean-based property registrars run.
        OAuthApplicationTestConfig.registerProperties(registry, REDIS, serviceStub, signingDirectory);
    }

    @BeforeEach
    void setUpBrowser() {
        when(eventPublisherMock.publish(any())).thenReturn(CompletableFuture.completedFuture(null));
        transport = HttpClient.newBuilder().connectTimeout(REQUEST_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(transport);
        factory.setReadTimeout(REQUEST_TIMEOUT);
        http = RestTestClient.bindToServer(factory).baseUrl(LOOPBACK_BASE + port).build();
        tenantId = UUID.randomUUID();
        userId = UUID.randomUUID();
        serviceStub.configure(tenantId, userId, EMAIL, PASSWORD, ISSUER);
    }

    @AfterEach
    void closeBrowser() {
        transport.close();
    }

    @ParameterizedTest
    @EnumSource(value = ClientAuthenticationMethod.class, names = {"NONE", "CLIENT_SECRET_BASIC"})
    void testWhenUserApproves_thenIssueUsableTokensRotateAndRevoke(ClientAuthenticationMethod authentication) throws Exception {
        createClient(authentication);
        var code = approveAuthorization();

        var issued = exchangeCode(code, TEST_CODE_VERIFIER).expectStatus().isOk()
                .expectHeader().valueEquals(HttpHeaders.CACHE_CONTROL, NO_STORE)
                .expectBody(TokenResponse.class).returnResult().getResponseBody();
        assertToken(issued);
        exchangeCode(code, TEST_CODE_VERIFIER).expectStatus().isBadRequest()
                .expectBody().jsonPath(ERROR_PATH).isEqualTo(TokenError.INVALID_GRANT.value());

        var registered = http.post().uri(RegisteredClientController.PATH.replace(VERSION_VARIABLE, API_VERSION))
                .headers(headers -> headers.setBearerAuth(issued.accessToken()))
                .contentType(MediaType.APPLICATION_JSON).body(createValidRegisteredClientRequest())
                .exchange().expectStatus().isCreated()
                .expectBody(RegisteredClientResponse.class).returnResult().getResponseBody();
        assertNotNull(registered);
        assertEquals(tenantId, jdbc.sql(CLIENT_TENANT_QUERY).param(CLIENT_ID_PARAMETER, registered.clientId())
                .query(UUID.class).single());

        var rotated = refresh(issued.refreshToken()).expectStatus().isOk()
                .expectBody(TokenResponse.class).returnResult().getResponseBody();
        assertToken(rotated);
        assertNotEquals(issued.refreshToken(), rotated.refreshToken());
        var form = new LinkedMultiValueMap<String, String>();
        form.add(TOKEN, rotated.refreshToken());
        postOAuth(TokenRevocationController.PATH, form).expectStatus().isOk().expectBody().isEmpty();
        refresh(rotated.refreshToken()).expectStatus().isBadRequest()
                .expectBody().jsonPath(ERROR_PATH).isEqualTo(TokenError.INVALID_GRANT.value());
    }

    @Test
    void testWhenPkceVerifierWrong_thenPreserveCodeForCorrectVerifier() throws Exception {
        createClient(ClientAuthenticationMethod.CLIENT_SECRET_BASIC);
        var code = approveAuthorization();

        exchangeCode(code, WRONG_VERIFIER).expectStatus().isBadRequest()
                .expectBody().jsonPath(ERROR_PATH).isEqualTo(TokenError.INVALID_GRANT.value());
        var issued = exchangeCode(code, TEST_CODE_VERIFIER).expectStatus().isOk()
                .expectBody(TokenResponse.class).returnResult().getResponseBody();

        assertToken(issued);
    }

    @Test
    void testWhenRotatedRefreshTokenReused_thenRejectItsReplacement() {
        createClient(ClientAuthenticationMethod.CLIENT_SECRET_BASIC);
        var issued = exchangeCode(approveAuthorization(), TEST_CODE_VERIFIER).expectStatus().isOk()
                .expectBody(TokenResponse.class).returnResult().getResponseBody();
        assertNotNull(issued);
        var rotated = refresh(issued.refreshToken()).expectStatus().isOk()
                .expectBody(TokenResponse.class).returnResult().getResponseBody();
        assertNotNull(rotated);

        refresh(issued.refreshToken()).expectStatus().isBadRequest()
                .expectBody().jsonPath(ERROR_PATH).isEqualTo(TokenError.INVALID_GRANT.value());
        refresh(rotated.refreshToken()).expectStatus().isBadRequest()
                .expectBody().jsonPath(ERROR_PATH).isEqualTo(TokenError.INVALID_GRANT.value());
    }

    @Test
    void testWhenCsrfMissingOrSessionLoggedOut_thenRejectForgedAndStaleRequests() {
        createClient(ClientAuthenticationMethod.NONE);
        beginAuthorization();
        var oldCsrf = csrf;
        var oldSession = sessionCookie.getValue();
        http.post().uri(AuthorizationLoginController.PATH).cookie(SESSION_COOKIE, oldSession)
                .contentType(MediaType.APPLICATION_JSON)
                .body(new AuthorizationLoginRequest(pending.attemptId(), EMAIL, PASSWORD))
                .exchange().expectStatus().isForbidden().expectBody();
        assertEquals(NO_CREDENTIAL_CALLS, serviceStub.credentialRequestCount());

        login();

        assertNotEquals(oldSession, sessionCookie.getValue());
        assertNotEquals(oldCsrf, csrf);
        consent(true, oldCsrf).expectStatus().isForbidden().expectBody();
        var loggedInSession = sessionCookie.getValue();
        var logout = http.post().uri(AuthorizationLogoutController.PATH).cookie(SESSION_COOKIE, loggedInSession)
                .header(pending.csrfHeaderName(), csrf).exchange().expectStatus().isNoContent().expectBody().isEmpty();
        assertEquals(Duration.ZERO, logout.getResponseCookies().getFirst(SESSION_COOKIE).getMaxAge());
        consent(true, csrf).expectStatus().isForbidden().expectBody();
        assertEquals(Long.valueOf(NO_CODES), jdbc.sql(CODE_COUNT_QUERY)
                .param(CLIENT_ID_PARAMETER, client.getClientId()).query(Long.class).single());
    }

    @Test
    void testWhenConsentDenied_thenRedirectErrorWithoutIssuingCode() {
        createClient(ClientAuthenticationMethod.NONE);
        beginAuthorization();
        login();

        var denial = consent(false, csrf).expectStatus().isSeeOther().expectBody().isEmpty();

        assertEquals(ACCESS_DENIED_CODE, responseParameter(denial.getResponseHeaders().getLocation(), ERROR));
        assertEquals(STATE, responseParameter(denial.getResponseHeaders().getLocation(), STATE_PARAMETER));
        assertEquals(Long.valueOf(NO_CODES), jdbc.sql(CODE_COUNT_QUERY)
                .param(CLIENT_ID_PARAMETER, client.getClientId()).query(Long.class).single());
        consent(true, csrf).expectStatus().isBadRequest().expectBody();
    }

    private void createClient(ClientAuthenticationMethod authentication) {
        var metadata = RegisteredClient.builder().clientId(UUID.randomUUID().toString()).clientName(CLIENT_NAME)
                .authenticationMethod(authentication).status(ClientStatus.ACTIVE)
                .type(authentication == ClientAuthenticationMethod.NONE ? ClientType.PUBLIC : ClientType.CONFIDENTIAL)
                .clientSecretHash(authentication == ClientAuthenticationMethod.NONE ? null : passwordEncoder.encode(CLIENT_SECRET))
                .redirectUris(Set.of(TEST_REDIRECT_URI)).grantTypes(Set.of(GrantType.AUTHORIZATION_CODE, GrantType.REFRESH_TOKEN))
                .responseTypes(Set.of(ResponseType.CODE)).scopes(SCOPES).build();
        client = TenantContext.callWithTenant(tenantId, () -> clients.save(metadata));
    }

    private void beginAuthorization() {
        var response = http.get().uri(builder -> builder.path(AuthorizationController.PATH)
                        .queryParam(RESPONSE_TYPE, ResponseType.CODE.value()).queryParam(CLIENT_ID, client.getClientId())
                        .queryParam(REDIRECT_URI, TEST_REDIRECT_URI).queryParam(SCOPE, String.join(SPACE, SCOPES))
                        .queryParam(STATE_PARAMETER, STATE).queryParam(CODE_CHALLENGE_PARAMETER, CODE_CHALLENGE)
                        .queryParam(CODE_CHALLENGE_METHOD, CodeChallengeMethod.S256.value()).build())
                .exchange().expectStatus().isOk().expectHeader().valueEquals(HttpHeaders.CACHE_CONTROL, NO_STORE)
                .expectBody(PendingAuthorizationResponse.class).returnResult();
        pending = response.getResponseBody();
        assertNotNull(pending);
        csrf = pending.csrfToken();
        sessionCookie = response.getResponseCookies().getFirst(SESSION_COOKIE);
        assertNotNull(sessionCookie);
        assertTrue(sessionCookie.isHttpOnly());
        assertTrue(sessionCookie.isSecure());
        assertEquals(SESSION_PATH, sessionCookie.getPath());
        assertEquals(SAME_SITE_LAX, sessionCookie.getSameSite().toLowerCase(Locale.ROOT));
    }

    private void login() {
        var response = http.post().uri(AuthorizationLoginController.PATH).cookie(SESSION_COOKIE, sessionCookie.getValue())
                .header(pending.csrfHeaderName(), csrf).contentType(MediaType.APPLICATION_JSON)
                .body(new AuthorizationLoginRequest(pending.attemptId(), EMAIL, PASSWORD))
                .exchange().expectStatus().isNoContent().expectBody().isEmpty();
        csrf = response.getResponseHeaders().getFirst(pending.csrfHeaderName());
        sessionCookie = response.getResponseCookies().getFirst(SESSION_COOKIE);
        assertNotNull(csrf);
        assertNotNull(sessionCookie);
    }

    private String approveAuthorization() {
        beginAuthorization();
        login();
        var response = consent(true, csrf).expectStatus().isSeeOther().expectBody().isEmpty();
        var callback = response.getResponseHeaders().getLocation();
        assertNotNull(callback);
        assertEquals(TEST_REDIRECT_URI, UriComponentsBuilder.fromUri(callback).replaceQuery(null).toUriString());
        assertEquals(STATE, responseParameter(callback, STATE_PARAMETER));
        return responseParameter(callback, CODE);
    }

    private RestTestClient.ResponseSpec consent(boolean approved, String csrfToken) {
        return http.post().uri(AuthorizationConsentController.PATH).cookie(SESSION_COOKIE, sessionCookie.getValue())
                .header(pending.csrfHeaderName(), csrfToken).contentType(MediaType.APPLICATION_JSON)
                .body(new AuthorizationConsentRequest(pending.attemptId(), approved)).exchange();
    }

    private RestTestClient.ResponseSpec exchangeCode(String code, String verifier) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add(GRANT_TYPE, GrantType.AUTHORIZATION_CODE.value());
        form.add(CODE, code);
        form.add(REDIRECT_URI, TEST_REDIRECT_URI);
        form.add(CODE_VERIFIER, verifier);
        return postOAuth(TokenController.PATH, form);
    }

    private RestTestClient.ResponseSpec refresh(String token) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add(GRANT_TYPE, GrantType.REFRESH_TOKEN.value());
        form.add(REFRESH_TOKEN, token);
        return postOAuth(TokenController.PATH, form);
    }

    private RestTestClient.ResponseSpec postOAuth(String path, MultiValueMap<String, String> form) {
        var request = http.post().uri(path).contentType(MediaType.APPLICATION_FORM_URLENCODED);
        if (client.getAuthenticationMethod() == ClientAuthenticationMethod.CLIENT_SECRET_BASIC) {
            request.header(HttpHeaders.AUTHORIZATION, basicAuthorization(client.getClientId(), CLIENT_SECRET));
        } else {
            form.add(CLIENT_ID, client.getClientId());
        }
        return request.body(form).exchange();
    }

    private void assertToken(TokenResponse token) throws Exception {
        assertNotNull(token);
        assertEquals(BEARER, token.tokenType());
        assertEquals(ACCESS_LIFETIME.toSeconds(), token.expiresIn());
        assertEquals(SCOPES, Set.copyOf(Arrays.asList(token.scope().split(SPACE))));
        assertNotNull(token.refreshToken());
        var jwksBytes = http.get().uri(JwksController.PATH + "/jwks").exchange().expectStatus().isOk()
                .expectBody().returnResult().getResponseBody();
        assertNotNull(jwksBytes);
        var jwksJson = new String(jwksBytes, StandardCharsets.UTF_8);
        serviceStub.publishJwks(jwksJson);
        var jwt = SignedJWT.parse(token.accessToken());
        var key = assertInstanceOf(ECKey.class, JWKSet.parse(jwksJson).getKeyByKeyId(jwt.getHeader().getKeyID()));
        assertTrue(jwt.verify(new ECDSAVerifier(key.toECPublicKey())));
        assertEquals("at+jwt", jwt.getHeader().getType().toString());
        assertEquals(userId.toString(), jwt.getJWTClaimsSet().getSubject());
        assertEquals(ISSUER, jwt.getJWTClaimsSet().getIssuer());
        assertEquals(List.of(OAuthApplicationTestConfig.AUDIENCE), jwt.getJWTClaimsSet().getAudience());
        assertEquals(tenantId.toString(), jwt.getJWTClaimsSet().getStringClaim(TENANT_CLAIM));
        assertEquals(client.getClientId(), jwt.getJWTClaimsSet().getStringClaim(CLIENT_ID));
        assertEquals(SCOPES, Set.copyOf(Arrays.asList(jwt.getJWTClaimsSet().getStringClaim(SCOPE).split(SPACE))));
        assertTrue(jwt.getJWTClaimsSet().getExpirationTime().toInstant().isAfter(Instant.now()));
    }

    private String responseParameter(URI location, String name) {
        assertNotNull(location);
        var value = UriComponentsBuilder.fromUri(location).build().getQueryParams().getFirst(name);
        assertNotNull(value);
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }
}
