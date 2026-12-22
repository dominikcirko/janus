package janus.auth.oauth2.token.application.service.testhelper;

import janus.auth.properties.TokenExchangeProperties;
import janus.auth.oauth2.token.application.service.RefreshTokenService;
import janus.auth.oauth2.token.application.service.TokenExchangeService;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.time.Duration;

@TestConfiguration(proxyBeanMethods = false)
@Import({TokenExchangeService.class, RefreshTokenService.class})
public class TokenConcurrencyTestConfig {

    private static final String AUDIENCE = "janus-api";
    private static final Duration ACCESS_LIFETIME = Duration.parse("PT10M");
    private static final Duration REFRESH_LIFETIME = Duration.parse("P30D");
    private static final Duration FAMILY_LIFETIME = Duration.parse("P90D");

    @Bean
    private TokenExchangeProperties tokenExchangeProperties() {
        return new TokenExchangeProperties(AUDIENCE, ACCESS_LIFETIME, REFRESH_LIFETIME, FAMILY_LIFETIME);
    }
}
