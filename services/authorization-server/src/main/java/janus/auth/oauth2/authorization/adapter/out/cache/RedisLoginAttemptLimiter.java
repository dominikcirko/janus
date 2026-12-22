package janus.auth.oauth2.authorization.adapter.out.cache;

import janus.auth.properties.LoginThrottleProperties;
import janus.auth.oauth2.authorization.application.port.out.LoginAttemptLimiter;
import janus.auth.oauth2.authorization.domain.exception.LoginRateLimitException;
import janus.common.config.cache.RedisCacheProperties;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Limits password guessing across sessions using a tenant/email counter.
 * The attempt limit and window are configured Janus policy.
 *
 * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-10.10">RFC 6749, Section 10.10</a>
 */
@Component
@RequiredArgsConstructor
public class RedisLoginAttemptLimiter implements LoginAttemptLimiter {

    private static final RedisScript<Long> LOGIN_RATE_LIMITER = RedisScript.of(
            new ClassPathResource("script/login-rate-limiter.lua"), Long.class);

    private final StringRedisTemplate redisTemplate;
    private final LoginThrottleProperties properties;
    private final RedisCacheProperties cacheProperties;

    @Override
    public void checkAllowed(UUID tenantId, String email) {
        String key = cacheProperties.namespace() + ":login-attempts:" + tenantId + ":" + hashEmail(email);
        Long retryAfterMillis;
        try {
            retryAfterMillis = redisTemplate.execute(
                    LOGIN_RATE_LIMITER,
                    List.of(key),
                    Long.toString(properties.attemptWindow().toMillis()),
                    Integer.toString(properties.maxAttempts()));
        } catch (DataAccessException _) {
            throw new InvalidServiceResponseException("Login attempt limiter is unavailable");
        }
        if (retryAfterMillis == null || retryAfterMillis < 0) {
            throw new InvalidServiceResponseException("Login attempt limiter returned an invalid result");
        }
        if (retryAfterMillis > 0) {
            throw new LoginRateLimitException(Math.ceilDiv(retryAfterMillis, 1000));
        }
    }

    private String hashEmail(String email) {
        var normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(normalizedEmail.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException _) {
            throw new InvalidConfigurationException("SHA-256 is required for login throttling");
        }
    }
}
