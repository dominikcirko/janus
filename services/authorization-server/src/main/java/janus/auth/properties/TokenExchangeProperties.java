package janus.auth.properties;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "janus.oauth2.token")
public record TokenExchangeProperties(
        String audience,
        Duration accessTokenLifetime,
        Duration refreshTokenLifetime,
        Duration refreshTokenFamilyLifetime
) {
    public TokenExchangeProperties {
        if (audience == null || audience.isBlank()) {
            throw new InvalidConfigurationException("janus.oauth2.token.audience must be configured");
        }
        requirePositiveLifetime(accessTokenLifetime, "access-token-lifetime");
        requirePositiveLifetime(refreshTokenLifetime, "refresh-token-lifetime");
        requirePositiveLifetime(refreshTokenFamilyLifetime, "refresh-token-family-lifetime");
    }

    private static void requirePositiveLifetime(Duration lifetime, String name) {
        if (lifetime == null || lifetime.toSeconds() <= 0) {
            throw new InvalidConfigurationException("janus.oauth2.token." + name + " must be at least one second");
        }
    }
}
