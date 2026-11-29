package janus.auth.config;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "janus.oauth2.token")
public record TokenExchangeProperties(String audience, Duration accessTokenLifetime) {
    public TokenExchangeProperties {
        if (audience == null || audience.isBlank()) {
            throw new InvalidConfigurationException("janus.oauth2.token.audience must be configured");
        }
        if (accessTokenLifetime == null || accessTokenLifetime.toSeconds() <= 0) {
            throw new InvalidConfigurationException("janus.oauth2.token.access-token-lifetime must be at least one second");
        }
    }
}
