package janus;

import janus.identity.IdentityServiceApplication;
import janus.identity.onboarding.adapter.in.web.InternalOrganizationOwnerRegistrationController;
import janus.identity.onboarding.adapter.in.web.dto.OrganizationOwnerRegistrationRequest;
import janus.identity.onboarding.adapter.in.web.dto.OrganizationOwnerRegistrationResponse;
import janus.identity.user.adapter.in.web.InternalAuthenticationController;
import janus.identity.user.adapter.in.web.InternalRegistrationController;
import janus.identity.user.adapter.in.web.UserController;
import janus.identity.user.adapter.in.web.dto.InternalAuthenticationRequest;
import janus.identity.user.adapter.in.web.dto.InternalAuthenticationResponse;
import janus.identity.user.adapter.in.web.dto.InternalRegistrationRequest;
import janus.identity.user.adapter.in.web.dto.InternalRegistrationResponse;
import janus.identity.user.domain.type.UserStatus;
import janus.testhelper.IdentityApplicationTestConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(classes = IdentityServiceApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(IdentityApplicationTestConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Testcontainers
public class IdentityApplicationIntegrationTest {

    @Container
    private static final GenericContainer<?> REDIS = new GenericContainer<>(
            DockerImageName.parse(IdentityApplicationTestConfig.REDIS_IMAGE))
            .withExposedPorts(IdentityApplicationTestConfig.REDIS_PORT);

    private static final String LOOPBACK_BASE = "http://127.0.0.1:";
    private static final String EMAIL = "identity-user@example.test";
    private static final String PASSWORD = "identity-user-password";
    private static final String WRONG_PASSWORD = "wrong-user-password";
    private static final String DISPLAY_NAME = "Identity test user";
    private static final String BEARER = "Bearer";
    private static final String NO_STORE = "no-store";
    private static final String ID_PARAMETER = "id";
    private static final String STATUS_PARAMETER = "status";
    private static final String STATUS_QUERY = "SELECT status FROM users WHERE id = :id";
    private static final String PASSWORD_QUERY = "SELECT password_hash FROM user_password WHERE id = :id";
    private static final String ACTIVATE_USER = "UPDATE users SET status = :status WHERE id = :id";
    private static final String API_VERSION = "1";
    private static final String OWNER_COUNT_QUERY = "SELECT count(*) FROM users WHERE tenant_id = :tenantId";
    private static final String TENANT_ID_PARAMETER = "tenantId";
    private static final String REPLAY_PASSWORD = "changed-password-on-retry";
    private static final String VALIDATION_ERROR = "VALIDATION_ERROR";
    private static final String ERROR_CODE_PATH = "$.error.errorCode";
    private static final long NO_ROWS = 0L;
    private static final long ONE_ROW = 1L;
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    @LocalServerPort
    private int port;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private HttpClient transport;
    private RestTestClient http;
    private UUID tenantId;

    @DynamicPropertySource
    static void applicationProperties(DynamicPropertyRegistry registry) {
        IdentityApplicationTestConfig.registerProperties(registry, REDIS);
    }

    @BeforeEach
    void setUpClient() {
        transport = HttpClient.newBuilder().connectTimeout(REQUEST_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(transport);
        factory.setReadTimeout(REQUEST_TIMEOUT);
        http = RestTestClient.bindToServer(factory).baseUrl(LOOPBACK_BASE + port).build();
        tenantId = UUID.randomUUID();
    }

    @AfterEach
    void closeClient() {
        transport.close();
    }

    @Test
    void testWhenUserRegisters_thenPersistPendingUserAndRejectLoginUntilActivated() {
        var user = register();

        assertEquals(UserStatus.PENDING_ACTIVATION.name(),
                jdbc.sql(STATUS_QUERY).param(ID_PARAMETER, user.userId()).query(String.class).single());
        assertTrue(passwordEncoder.matches(PASSWORD,
                jdbc.sql(PASSWORD_QUERY).param(ID_PARAMETER, user.userId()).query(String.class).single()));
        authenticate(PASSWORD).expectStatus().isForbidden().expectBody().isEmpty();
    }

    @Test
    void testWhenActiveUserAuthenticates_thenVerifyPasswordTenantAndServiceCredential() {
        var user = register();
        jdbc.sql(ACTIVATE_USER).param(STATUS_PARAMETER, UserStatus.ACTIVE.name())
                .param(ID_PARAMETER, user.userId()).update();

        var authenticated = authenticate(PASSWORD).expectStatus().isOk()
                .expectHeader().valueEquals(HttpHeaders.CACHE_CONTROL, NO_STORE)
                .expectBody(InternalAuthenticationResponse.class).returnResult().getResponseBody();

        assertNotNull(authenticated);
        assertEquals(user.userId(), authenticated.userId());
        authenticate(WRONG_PASSWORD).expectStatus().isForbidden().expectBody().isEmpty();
        http.post().uri(InternalAuthenticationController.PATH)
                .headers(headers -> headers.setBearerAuth(IdentityApplicationTestConfig.SERVICE_TOKEN))
                .contentType(MediaType.APPLICATION_JSON)
                .body(new InternalAuthenticationRequest(UUID.randomUUID(), EMAIL, PASSWORD))
                .exchange().expectStatus().isForbidden().expectBody().isEmpty();
        http.post().uri(InternalAuthenticationController.PATH).contentType(MediaType.APPLICATION_JSON)
                .body(new InternalAuthenticationRequest(tenantId, EMAIL, PASSWORD)).exchange()
                .expectStatus().isUnauthorized().expectHeader().valueEquals(HttpHeaders.WWW_AUTHENTICATE, BEARER)
                .expectBody().isEmpty();
        http.get().uri(UserController.PATH.replace("{version}", API_VERSION)).exchange()
                .expectStatus().isUnauthorized().expectHeader().valueEquals(HttpHeaders.WWW_AUTHENTICATE, BEARER)
                .expectBody();
    }

    private InternalRegistrationResponse register() {
        var response = http.post().uri(InternalRegistrationController.PATH)
                .headers(headers -> headers.setBearerAuth(IdentityApplicationTestConfig.SERVICE_TOKEN))
                .contentType(MediaType.APPLICATION_JSON)
                .body(new InternalRegistrationRequest(tenantId, EMAIL, PASSWORD, DISPLAY_NAME, null, null, null, Map.of()))
                .exchange().expectStatus().isCreated()
                .expectBody(InternalRegistrationResponse.class).returnResult().getResponseBody();
        assertNotNull(response);
        return response;
    }

    @Test
    void testWhenOwnerRegistersOverHttp_thenRequireOnboardingTokenAndPreserveCredentialsOnRetry() {
        var requestId = UUID.randomUUID();
        var request = new OrganizationOwnerRegistrationRequest(requestId, tenantId, EMAIL, PASSWORD, DISPLAY_NAME);

        http.post().uri(InternalOrganizationOwnerRegistrationController.PATH)
                .headers(headers -> headers.setBearerAuth(IdentityApplicationTestConfig.SERVICE_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).body(request).exchange()
                .expectStatus().isUnauthorized().expectHeader().valueEquals(HttpHeaders.WWW_AUTHENTICATE, BEARER)
                .expectBody().isEmpty();
        http.post().uri(InternalOrganizationOwnerRegistrationController.PATH)
                .contentType(MediaType.APPLICATION_JSON).body(request).exchange()
                .expectStatus().isUnauthorized().expectBody().isEmpty();
        http.post().uri(InternalOrganizationOwnerRegistrationController.PATH)
                .headers(headers -> {
                    headers.setBearerAuth(IdentityApplicationTestConfig.ONBOARDING_SERVICE_TOKEN);
                    headers.add(HttpHeaders.AUTHORIZATION, BEARER + " " + IdentityApplicationTestConfig.SERVICE_TOKEN);
                }).contentType(MediaType.APPLICATION_JSON).body(request).exchange()
                .expectStatus().isUnauthorized().expectBody().isEmpty();
        assertEquals(NO_ROWS, jdbc.sql(OWNER_COUNT_QUERY).param(TENANT_ID_PARAMETER, tenantId).query(Long.class).single());

        var registered = http.post().uri(InternalOrganizationOwnerRegistrationController.PATH)
                .headers(headers -> headers.setBearerAuth(IdentityApplicationTestConfig.ONBOARDING_SERVICE_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).body(request).exchange()
                .expectStatus().isOk().expectHeader().valueEquals(HttpHeaders.CACHE_CONTROL, NO_STORE)
                .expectBody(OrganizationOwnerRegistrationResponse.class).returnResult().getResponseBody();
        assertNotNull(registered);
        var originalHash = jdbc.sql(PASSWORD_QUERY).param(ID_PARAMETER, registered.userId()).query(String.class).single();
        var replay = new OrganizationOwnerRegistrationRequest(requestId, tenantId, EMAIL, REPLAY_PASSWORD, DISPLAY_NAME);
        var replayed = http.post().uri(InternalOrganizationOwnerRegistrationController.PATH)
                .headers(headers -> headers.setBearerAuth(IdentityApplicationTestConfig.ONBOARDING_SERVICE_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).body(replay).exchange().expectStatus().isOk()
                .expectBody(OrganizationOwnerRegistrationResponse.class).returnResult().getResponseBody();

        assertEquals(registered, replayed);
        assertEquals(originalHash, jdbc.sql(PASSWORD_QUERY).param(ID_PARAMETER, registered.userId()).query(String.class).single());
        assertEquals(UserStatus.ACTIVE.name(), jdbc.sql(STATUS_QUERY).param(ID_PARAMETER, registered.userId())
                .query(String.class).single());
        assertEquals(ONE_ROW, jdbc.sql(OWNER_COUNT_QUERY).param(TENANT_ID_PARAMETER, tenantId).query(Long.class).single());
        var authenticated = authenticate(PASSWORD).expectStatus().isOk()
                .expectBody(InternalAuthenticationResponse.class).returnResult().getResponseBody();
        assertNotNull(authenticated);
        assertEquals(registered.userId(), authenticated.userId());
        authenticate(REPLAY_PASSWORD).expectStatus().isForbidden().expectBody().isEmpty();
        http.post().uri(InternalAuthenticationController.PATH)
                .headers(headers -> headers.setBearerAuth(IdentityApplicationTestConfig.SERVICE_TOKEN))
                .contentType(MediaType.APPLICATION_JSON)
                .body(new InternalAuthenticationRequest(UUID.randomUUID(), EMAIL, PASSWORD)).exchange()
                .expectStatus().isForbidden().expectBody().isEmpty();
    }

    @Test
    void testWhenOwnerRequestHasNoTenant_thenRejectBeforeCreatingAccount() {
        var request = new OrganizationOwnerRegistrationRequest(UUID.randomUUID(), null, EMAIL, PASSWORD, DISPLAY_NAME);

        http.post().uri(InternalOrganizationOwnerRegistrationController.PATH)
                .headers(headers -> headers.setBearerAuth(IdentityApplicationTestConfig.ONBOARDING_SERVICE_TOKEN))
                .contentType(MediaType.APPLICATION_JSON).body(request).exchange().expectStatus().isBadRequest()
                .expectBody().jsonPath(ERROR_CODE_PATH).isEqualTo(VALIDATION_ERROR);

        assertEquals(NO_ROWS, jdbc.sql(OWNER_COUNT_QUERY).param(TENANT_ID_PARAMETER, tenantId).query(Long.class).single());
    }

    private RestTestClient.ResponseSpec authenticate(String password) {
        return http.post().uri(InternalAuthenticationController.PATH)
                .headers(headers -> headers.setBearerAuth(IdentityApplicationTestConfig.SERVICE_TOKEN))
                .contentType(MediaType.APPLICATION_JSON)
                .body(new InternalAuthenticationRequest(tenantId, EMAIL, password)).exchange();
    }
}
