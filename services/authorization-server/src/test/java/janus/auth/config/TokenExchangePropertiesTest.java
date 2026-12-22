package janus.auth.config;

import janus.auth.properties.TokenExchangeProperties;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Duration;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class TokenExchangePropertiesTest {

    private static final String AUDIENCE = "janus-api";
    private static final Duration VALID_LIFETIME = Duration.parse("PT1S");
    private static final String AUDIENCE_REQUIRED = "janus.oauth2.token.audience must be configured";
    private static final String ACCESS_LIFETIME_REQUIRED = "janus.oauth2.token.access-token-lifetime must be at least one second";
    private static final String REFRESH_LIFETIME_REQUIRED = "janus.oauth2.token.refresh-token-lifetime must be at least one second";
    private static final String FAMILY_LIFETIME_REQUIRED = "janus.oauth2.token.refresh-token-family-lifetime must be at least one second";

    @ParameterizedTest
    @MethodSource("blankAudiences")
    void testWhenAudienceMissingOrBlank_thenRejectConfiguration(String audience) {
        var failure = assertThrows(InvalidConfigurationException.class,
                () -> new TokenExchangeProperties(audience, VALID_LIFETIME, VALID_LIFETIME, VALID_LIFETIME));

        assertEquals(AUDIENCE_REQUIRED, failure.getMessage());
    }

    @ParameterizedTest
    @MethodSource("invalidLifetimes")
    void testWhenAccessLifetimeInvalid_thenRejectConfiguration(Duration lifetime) {
        var failure = assertThrows(InvalidConfigurationException.class,
                () -> new TokenExchangeProperties(AUDIENCE, lifetime, VALID_LIFETIME, VALID_LIFETIME));

        assertEquals(ACCESS_LIFETIME_REQUIRED, failure.getMessage());
    }

    @ParameterizedTest
    @MethodSource("invalidLifetimes")
    void testWhenRefreshLifetimeInvalid_thenRejectConfiguration(Duration lifetime) {
        var failure = assertThrows(InvalidConfigurationException.class,
                () -> new TokenExchangeProperties(AUDIENCE, VALID_LIFETIME, lifetime, VALID_LIFETIME));

        assertEquals(REFRESH_LIFETIME_REQUIRED, failure.getMessage());
    }

    @ParameterizedTest
    @MethodSource("invalidLifetimes")
    void testWhenFamilyLifetimeInvalid_thenRejectConfiguration(Duration lifetime) {
        var failure = assertThrows(InvalidConfigurationException.class,
                () -> new TokenExchangeProperties(AUDIENCE, VALID_LIFETIME, VALID_LIFETIME, lifetime));

        assertEquals(FAMILY_LIFETIME_REQUIRED, failure.getMessage());
    }

    @Test
    void testWhenAllLifetimesAtMinimum_thenAcceptConfiguration() {
        assertDoesNotThrow(() -> new TokenExchangeProperties(AUDIENCE, VALID_LIFETIME, VALID_LIFETIME, VALID_LIFETIME));
    }

    private static Stream<String> blankAudiences() {
        return Stream.of(null, "", " ", "\t", "\n", "\u2003");
    }

    private static Stream<Duration> invalidLifetimes() {
        return Stream.of(null, Duration.ZERO, Duration.parse("-PT1S"), Duration.parse("PT0.999S"));
    }
}
