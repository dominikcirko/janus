package janus.testhelper;

import janus.TestcontainersConfiguration;
import janus.auth.jose.jwk.application.service.Pkcs12SigningKeyStore;
import janus.auth.jose.jwk.application.service.SigningKeyManager;
import janus.auth.jose.jwk.application.service.X509CertificateIssuer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;

import java.nio.file.Path;
import java.time.Duration;
import java.util.UUID;

@TestConfiguration(proxyBeanMethods = false)
@Import(TestcontainersConfiguration.class)
public class OAuthApplicationTestConfig {

    public static final String REDIS_IMAGE = "redis:8.10.3-alpine";
    public static final int REDIS_PORT = 6379;
    private static final int LOGIN_ATTEMPTS = 5;
    private static final int CLEANUP_BATCH_SIZE = 100;
    private static final long CLOCK_SKEW_SECONDS = 0L;
    private static final Duration REDIS_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);
    private static final Duration CLEANUP_INTERVAL = Duration.ofHours(1);
    private static final Duration ACCESS_LIFETIME = Duration.ofMinutes(10);
    private static final Duration REFRESH_LIFETIME = Duration.ofDays(30);
    private static final Duration FAMILY_LIFETIME = Duration.ofDays(90);
    private static final String KEYSTORE_FILENAME = "signing-keys.p12";
    private static final String KEYSTORE_PASSWORD = "oauth-test-keystore-password";
    public static final String DASHBOARD_REDIRECT_URI = "http://localhost:4200/auth/callback";
    public static final String DASHBOARD_CLIENT_ID = "dashboard-login-client";
    public static final UUID DASHBOARD_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000201");
    public static final String DASHBOARD_ISSUER = "https://authorization.example/dashboard";
    private static final String TENANT_ENVIRONMENT = "DEVELOPMENT";
    public static final String AUDIENCE = "janus-api";
    private static final String KAFKA_BOOTSTRAP_SERVERS = "127.0.0.1:9092";
    private static final String EVENTS_TOPIC = "janus.events";
    private static final String EVENT_SCHEMA_VERSION = "1";
    private static final String SCHEMA_REGISTRY_URL = "http://registry.example/apis/registry/v3";
    private static final int OUTBOX_BATCH_SIZE = 100;
    private static final double OUTBOX_RETRY_MULTIPLIER = 2.0;
    private static final Duration OUTBOX_POLL_INTERVAL = Duration.ofSeconds(1);
    private static final Duration OUTBOX_CLAIM_DURATION = Duration.ofMinutes(5);
    private static final Duration OUTBOX_PUBLISH_TIMEOUT = Duration.ofMinutes(2);
    private static final Duration OUTBOX_INITIAL_RETRY_DELAY = Duration.ofSeconds(1);
    private static final Duration OUTBOX_MAX_RETRY_DELAY = Duration.ofMinutes(1);

    public static void registerProperties(DynamicPropertyRegistry registry,
                                          GenericContainer<?> redisContainer, OAuthServiceStub stub,
                                          Path signingDirectory) {
        var keyStorePath = signingDirectory.resolve(KEYSTORE_FILENAME);
        var signingKeyStore = new Pkcs12SigningKeyStore(KEYSTORE_PASSWORD, keyStorePath.toString());
        var signingKeyManager = new SigningKeyManager(signingKeyStore, new X509CertificateIssuer());
        signingKeyManager.prepareSigningKeys();

        registry.add("spring.data.redis.host", redisContainer::getHost);
        registry.add("spring.data.redis.port", () -> redisContainer.getMappedPort(REDIS_PORT));
        registry.add("spring.data.redis.password", () -> "");
        registry.add("spring.data.redis.connect-timeout", () -> REDIS_TIMEOUT);
        registry.add("spring.data.redis.timeout", () -> REDIS_TIMEOUT);
        registry.add("janus.cache.namespace", () -> "oauth-flow-tests");
        registry.add("janus.cache.tenant-issuer-ttl", () -> CACHE_TTL);
        registry.add("janus.events.kafka.bootstrap-servers", () -> KAFKA_BOOTSTRAP_SERVERS);
        registry.add("janus.events.kafka.topic", () -> EVENTS_TOPIC);
        registry.add("janus.events.kafka.schema-version", () -> EVENT_SCHEMA_VERSION);
        registry.add("janus.outbox.poll-interval", () -> OUTBOX_POLL_INTERVAL);
        registry.add("janus.outbox.batch-size", () -> OUTBOX_BATCH_SIZE);
        registry.add("janus.outbox.claim-duration", () -> OUTBOX_CLAIM_DURATION);
        registry.add("janus.outbox.publish-timeout", () -> OUTBOX_PUBLISH_TIMEOUT);
        registry.add("janus.outbox.initial-retry-delay", () -> OUTBOX_INITIAL_RETRY_DELAY);
        registry.add("janus.outbox.max-retry-delay", () -> OUTBOX_MAX_RETRY_DELAY);
        registry.add("janus.outbox.retry-multiplier", () -> OUTBOX_RETRY_MULTIPLIER);
        registry.add("janus.schema.registry.url", () -> SCHEMA_REGISTRY_URL);
        registry.add("janus.security.audience", () -> AUDIENCE);
        registry.add("janus.security.tenant-issuer-service-url", stub::baseUrl);
        registry.add("janus.security.identity-service-url", stub::baseUrl);
        registry.add("janus.security.tenant-issuer-service-token", () -> OAuthServiceStub.SERVICE_TOKEN);
        registry.add("janus.security.credential-verification-service-token", () -> OAuthServiceStub.SERVICE_TOKEN);
        registry.add("janus.security.organization-onboarding-service-token", () -> OAuthServiceStub.ONBOARDING_SERVICE_TOKEN);
        registry.add("janus.onboarding.issuer-base-url", stub::baseUrl);
        registry.add("janus.onboarding.dashboard-redirect-uri", () -> DASHBOARD_REDIRECT_URI);
        registry.add("janus.dashboard.client-id", () -> DASHBOARD_CLIENT_ID);
        registry.add("janus.onboarding.tenant-environment", () -> TENANT_ENVIRONMENT);
        registry.add("janus.security.clock-skew-seconds", () -> CLOCK_SKEW_SECONDS);
        registry.add("janus.jose.jwks-uri", () -> stub.baseUrl() + OAuthServiceStub.JWKS_PATH);
        registry.add("janus.jose.x5u_base_url", stub::baseUrl);
        registry.add("janus.signing.keystore.path", keyStorePath::toString);
        registry.add("janus.signing.keystore.password", () -> KEYSTORE_PASSWORD);
        registry.add("janus.oauth2.cleanup.interval", () -> CLEANUP_INTERVAL);
        registry.add("janus.oauth2.cleanup.batch-size", () -> CLEANUP_BATCH_SIZE);
        registry.add("janus.oauth2.login.max-attempts", () -> LOGIN_ATTEMPTS);
        registry.add("janus.oauth2.login.attempt-window", () -> CACHE_TTL);
        registry.add("janus.oauth2.token.audience", () -> AUDIENCE);
        registry.add("janus.oauth2.token.access-token-lifetime", () -> ACCESS_LIFETIME);
        registry.add("janus.oauth2.token.refresh-token-lifetime", () -> REFRESH_LIFETIME);
        registry.add("janus.oauth2.token.refresh-token-family-lifetime", () -> FAMILY_LIFETIME);
    }
}
