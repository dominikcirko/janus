package janus.tenancy.tenant.adapter.in.web.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class InternalServiceAuthenticatorTest {

    private static final String SERVICE_TOKEN = "tenant-service-test-token";
    private static final String BEARER_PREFIX = "Bearer ";

    @ParameterizedTest
    @MethodSource("blankConfiguredTokens")
    void testWhenConfiguredTokenBlank_thenRejectEvenMatchingEmptyCredential(String configuredToken) {
        var authenticator = new InternalServiceAuthenticator(configuredToken);

        assertFalse(authenticator.isAuthenticated(BEARER_PREFIX));
        assertFalse(authenticator.isAuthenticated(BEARER_PREFIX + SERVICE_TOKEN));
    }

    @Test
    void testWhenConfiguredTokenHasSurroundingWhitespace_thenStripItBeforeComparison() {
        var authenticator = new InternalServiceAuthenticator(" \t" + SERVICE_TOKEN + "\u2003\n");

        assertTrue(authenticator.isAuthenticated(BEARER_PREFIX + SERVICE_TOKEN));
    }

    @Test
    void testWhenConfiguredTokenUsesUnicode_thenCompareItsCompleteUtf8Value() {
        var token = "ténant-服务";
        var authenticator = new InternalServiceAuthenticator(token);

        assertTrue(authenticator.isAuthenticated(BEARER_PREFIX + token));
        assertFalse(authenticator.isAuthenticated(BEARER_PREFIX + token + "-suffix"));
    }

    private static Stream<String> blankConfiguredTokens() {
        return Stream.of("", " \t\n", "\u2003");
    }
}
