package janus.testhelper;

import janus.TestcontainersConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.testcontainers.containers.GenericContainer;

import java.time.Duration;

@TestConfiguration(proxyBeanMethods = false)
@Import(TestcontainersConfiguration.class)
public class IdentityApplicationTestConfig {

    public static final String SERVICE_TOKEN = "application-test-service-token";
    public static final String ONBOARDING_SERVICE_TOKEN = "application-test-onboarding-token";
    public static final String REDIS_IMAGE = "redis:8.10.3-alpine";
    private static final String UNUSED_SERVICE_URL = "http://127.0.0.1:1";
    public static final int REDIS_PORT = 6379;
    private static final long CLOCK_SKEW_SECONDS = 0L;
    private static final Duration REDIS_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);

    public static void registerProperties(DynamicPropertyRegistry registry, GenericContainer<?> redisContainer) {
        registry.add("spring.data.redis.host", redisContainer::getHost);
        registry.add("spring.data.redis.port", () -> redisContainer.getMappedPort(REDIS_PORT));
        registry.add("spring.data.redis.password", () -> "");
        registry.add("spring.data.redis.connect-timeout", () -> REDIS_TIMEOUT);
        registry.add("spring.data.redis.timeout", () -> REDIS_TIMEOUT);
        registry.add("janus.cache.namespace", () -> "identity-startup-tests");
        registry.add("janus.cache.tenant-issuer-ttl", () -> CACHE_TTL);
        registry.add("janus.dashboard.account-tenant-id", () -> "00000000-0000-0000-0000-000000000001");
        registry.add("janus.security.audience", () -> "identity-service");
        registry.add("janus.security.tenant-issuer-service-url", () -> UNUSED_SERVICE_URL);
        registry.add("janus.security.tenant-issuer-service-token", () -> SERVICE_TOKEN);
        registry.add("janus.security.credential-verification-service-token", () -> SERVICE_TOKEN);
        registry.add("janus.security.organization-onboarding-service-token", () -> ONBOARDING_SERVICE_TOKEN);
        registry.add("janus.security.clock-skew-seconds", () -> CLOCK_SKEW_SECONDS);
        registry.add("janus.jose.jwks-uri", () -> UNUSED_SERVICE_URL + "/jwks");

    }
}
