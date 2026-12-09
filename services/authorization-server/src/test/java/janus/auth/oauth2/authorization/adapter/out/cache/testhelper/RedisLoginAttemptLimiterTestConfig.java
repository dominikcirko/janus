package janus.auth.oauth2.authorization.adapter.out.cache.testhelper;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

import java.time.Duration;

@TestConfiguration(proxyBeanMethods = false)
public class RedisLoginAttemptLimiterTestConfig {

    private static final String REDIS_IMAGE = "redis:8.10.3-alpine";
    private static final int REDIS_PORT = 6379;
    private static final Duration COMMAND_TIMEOUT = Duration.ofSeconds(5);

    @Bean(initMethod = "start", destroyMethod = "stop")
    private GenericContainer<?> redisContainer() {
        return new GenericContainer<>(DockerImageName.parse(REDIS_IMAGE)).withExposedPorts(REDIS_PORT);
    }

    @Bean
    private LettuceConnectionFactory redisConnectionFactory(GenericContainer<?> redisContainer) {
        var server = new RedisStandaloneConfiguration(
                redisContainer.getHost(), redisContainer.getMappedPort(REDIS_PORT));
        var client = LettuceClientConfiguration.builder()
                .commandTimeout(COMMAND_TIMEOUT)
                .shutdownTimeout(Duration.ZERO)
                .build();
        return new LettuceConnectionFactory(server, client);
    }

    @Bean
    private StringRedisTemplate redisTemplate(LettuceConnectionFactory redisConnectionFactory) {
        return new StringRedisTemplate(redisConnectionFactory);
    }
}
