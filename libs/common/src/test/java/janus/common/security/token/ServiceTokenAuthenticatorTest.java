package janus.common.security.token;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.NullSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ServiceTokenAuthenticatorTest {

    private static final String TOKEN = "internal-service-secret";
    private static final String EMPTY = "";
    private static final String BEARER = "Bearer ";
    private static final String WHITESPACE = " \t\n\u2003";
    private static final String UNICODE_TOKEN = "ténant-服务";
    private static final List<String> INVALID_AUTHORIZATIONS = List.of(
            EMPTY, WHITESPACE, "Basic " + TOKEN, "Bearer", "Bearer\t" + TOKEN,
            BEARER, BEARER + "wrong-secret", BEARER + TOKEN + "suffix", BEARER + TOKEN + WHITESPACE);
    private static final List<String> BLANK_TOKENS = List.of(EMPTY, WHITESPACE);

    @Test
    void testWhenHeaderHasBearerSchemeAndMatchingToken_thenAuthenticate() {
        var authenticator = new ServiceTokenAuthenticator(TOKEN);

        assertTrue(authenticator.isAuthenticated(BEARER + TOKEN));
        assertTrue(authenticator.isAuthenticated("bEaReR " + TOKEN));
        assertTrue(authenticator.isAuthenticated(BEARER + WHITESPACE + TOKEN));
    }

    @ParameterizedTest
    @NullSource
    @FieldSource("INVALID_AUTHORIZATIONS")
    void testWhenAuthorizationMissingMalformedOrDifferent_thenReject(String authorization) {
        var authenticator = new ServiceTokenAuthenticator(TOKEN);

        assertFalse(authenticator.isAuthenticated(authorization));
    }

    @ParameterizedTest
    @FieldSource("BLANK_TOKENS")
    void testWhenConfiguredTokenBlank_thenNeverAuthenticate(String token) {
        var authenticator = new ServiceTokenAuthenticator(token);

        assertFalse(authenticator.isAuthenticated(BEARER));
        assertFalse(authenticator.isAuthenticated(BEARER + TOKEN));
    }

    @Test
    void testWhenConfiguredTokenContainsUnicodeAndSurroundingWhitespace_thenCompareCompleteUtf8Token() {
        var authenticator = new ServiceTokenAuthenticator(WHITESPACE + UNICODE_TOKEN + WHITESPACE);

        assertTrue(authenticator.isAuthenticated(BEARER + UNICODE_TOKEN));
        assertFalse(authenticator.isAuthenticated(BEARER + UNICODE_TOKEN + TOKEN));
    }

    @Test
    void testWhenOtherServiceCredentialIsPresented_thenKeepAuthenticatorsIndependent() {
        var first = new ServiceTokenAuthenticator(TOKEN);
        var other = new ServiceTokenAuthenticator(UNICODE_TOKEN);

        assertTrue(first.isAuthenticated(BEARER + TOKEN));
        assertFalse(other.isAuthenticated(BEARER + TOKEN));
        assertTrue(other.isAuthenticated(BEARER + UNICODE_TOKEN));
        assertFalse(first.isAuthenticated(BEARER + UNICODE_TOKEN));
    }
}
