package janus.testhelper;

import janus.TestcontainersConfiguration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;

@TestConfiguration(proxyBeanMethods = false)
@Import(TestcontainersConfiguration.class)
public class IdentityApplicationTestConfig {

    public static final String SERVICE_TOKEN = "application-test-service-token";
    private static final String REDIS_IMAGE = "redis:8.10.3-alpine";
    private static final String UNUSED_SERVICE_URL = "http://127.0.0.1:1";
    private static final int REDIS_PORT = 6379;
    private static final long CLOCK_SKEW_SECONDS = 0L;
    private static final Duration REDIS_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);

    @Bean(initMethod = "start", destroyMethod = "stop")
    private GenericContainer<?> redisContainer() {
        return new GenericContainer<>(DockerImageName.parse(REDIS_IMAGE)).withExposedPorts(REDIS_PORT);
    }

    @Bean
    private DynamicPropertyRegistrar applicationProperties(
            @Qualifier("redisContainer") GenericContainer<?> redisContainer) {
        return registry -> {
            registry.add("spring.data.redis.host", redisContainer::getHost);
            registry.add("spring.data.redis.port", () -> redisContainer.getMappedPort(REDIS_PORT));
            registry.add("spring.data.redis.password", () -> "");
            registry.add("spring.data.redis.connect-timeout", () -> REDIS_TIMEOUT);
            registry.add("spring.data.redis.timeout", () -> REDIS_TIMEOUT);
            registry.add("janus.cache.namespace", () -> "identity-startup-tests");
            registry.add("janus.cache.tenant-issuer-ttl", () -> CACHE_TTL);
            registry.add("janus.security.audience", () -> "identity-service");
            registry.add("janus.security.tenant-issuer-service-url", () -> UNUSED_SERVICE_URL);
            registry.add("janus.security.tenant-issuer-service-token", () -> SERVICE_TOKEN);
            registry.add("janus.security.credential-verification-service-token", () -> SERVICE_TOKEN);
            registry.add("janus.security.clock-skew-seconds", () -> CLOCK_SKEW_SECONDS);
            registry.add("janus.jose.jwks-uri", () -> UNUSED_SERVICE_URL + "/jwks");
        };
    }
}
