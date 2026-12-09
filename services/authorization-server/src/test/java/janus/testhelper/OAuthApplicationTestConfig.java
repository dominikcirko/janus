package janus.testhelper;

import jakarta.annotation.PreDestroy;
import janus.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

@TestConfiguration(proxyBeanMethods = false)
@Import(TestcontainersConfiguration.class)
public class OAuthApplicationTestConfig {

    private static final String REDIS_IMAGE = "redis:8.10.3-alpine";
    private static final int REDIS_PORT = 6379;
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
    public static final String AUDIENCE = "janus-api";

    private final Path signingDirectory;

    public OAuthApplicationTestConfig() throws IOException {
        signingDirectory = Files.createTempDirectory("janus-oauth-test-");
    }

    @Bean(initMethod = "start", destroyMethod = "stop")
    private GenericContainer<?> redisContainer() {
        return new GenericContainer<>(DockerImageName.parse(REDIS_IMAGE)).withExposedPorts(REDIS_PORT);
    }

    @Bean(destroyMethod = "close")
    private OAuthServiceStub oauthServiceStub() throws IOException {
        return new OAuthServiceStub();
    }

    @Bean
    private DynamicPropertyRegistrar applicationProperties(
            @Qualifier("redisContainer") GenericContainer<?> redisContainer, OAuthServiceStub stub) {
        return registry -> {
            registry.add("spring.data.redis.host", redisContainer::getHost);
            registry.add("spring.data.redis.port", () -> redisContainer.getMappedPort(REDIS_PORT));
            registry.add("spring.data.redis.password", () -> "");
            registry.add("spring.data.redis.connect-timeout", () -> REDIS_TIMEOUT);
            registry.add("spring.data.redis.timeout", () -> REDIS_TIMEOUT);
            registry.add("janus.cache.namespace", () -> "oauth-flow-tests");
            registry.add("janus.cache.tenant-issuer-ttl", () -> CACHE_TTL);
            registry.add("janus.security.audience", () -> AUDIENCE);
            registry.add("janus.security.tenant-issuer-service-url", stub::baseUrl);
            registry.add("janus.security.identity-service-url", stub::baseUrl);
            registry.add("janus.security.tenant-issuer-service-token", () -> OAuthServiceStub.SERVICE_TOKEN);
            registry.add("janus.security.credential-verification-service-token", () -> OAuthServiceStub.SERVICE_TOKEN);
            registry.add("janus.security.clock-skew-seconds", () -> CLOCK_SKEW_SECONDS);
            registry.add("janus.jose.jwks-uri", () -> stub.baseUrl() + OAuthServiceStub.JWKS_PATH);
            registry.add("janus.jose.x5u_base_url", stub::baseUrl);
            registry.add("janus.signing.keystore.path", () -> signingDirectory.resolve(KEYSTORE_FILENAME).toString());
            registry.add("janus.signing.keystore.password", () -> "oauth-test-keystore-password");
            registry.add("janus.oauth2.cleanup.interval", () -> CLEANUP_INTERVAL);
            registry.add("janus.oauth2.cleanup.batch-size", () -> CLEANUP_BATCH_SIZE);
            registry.add("janus.oauth2.login.max-attempts", () -> LOGIN_ATTEMPTS);
            registry.add("janus.oauth2.login.attempt-window", () -> CACHE_TTL);
            registry.add("janus.oauth2.token.audience", () -> AUDIENCE);
            registry.add("janus.oauth2.token.access-token-lifetime", () -> ACCESS_LIFETIME);
            registry.add("janus.oauth2.token.refresh-token-lifetime", () -> REFRESH_LIFETIME);
            registry.add("janus.oauth2.token.refresh-token-family-lifetime", () -> FAMILY_LIFETIME);
        };
    }

    @PreDestroy
    private void removeSigningKeys() throws IOException {
        Files.deleteIfExists(signingDirectory.resolve(KEYSTORE_FILENAME));
        Files.deleteIfExists(signingDirectory);
    }
}
