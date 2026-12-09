package janus.auth.oauth2.common;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class RedirectUriParametersTest {

    private static final String HTTPS_CALLBACK = "https://client.example.com/callback";
    private static final String OPAQUE_CALLBACK = "com.example.app:callback";
    private static final String QUERY_SEPARATOR = "?";

    @ParameterizedTest
    @MethodSource("reservedCallbacks")
    void testWhenReservedResponseParameterPresent_thenDetectRawAndEncodedNames(URI callback) {
        assertTrue(RedirectUriParameters.containsResponseParameter(callback));
    }

    @ParameterizedTest
    @ValueSource(strings = {"?code", "?state=first=second", "?locale=en&error=value&next=page"})
    void testWhenReservedParameterHasNoValueOrFollowsOtherParameters_thenDetectIt(String query) {
        assertTrue(RedirectUriParameters.containsResponseParameter(URI.create(HTTPS_CALLBACK + query)));
        assertTrue(RedirectUriParameters.containsResponseParameter(URI.create(OPAQUE_CALLBACK + query)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", QUERY_SEPARATOR, "?locale=en", "?return_to=code%3Dvalue", "?CODE=value", "#state=value"})
    void testWhenOnlyUnrelatedQueryNamesOrFragmentPresent_thenDoNotTreatThemAsResponseParameters(String suffix) {
        assertFalse(RedirectUriParameters.containsResponseParameter(URI.create(HTTPS_CALLBACK + suffix)));
        assertFalse(RedirectUriParameters.containsResponseParameter(URI.create(OPAQUE_CALLBACK + suffix)));
    }

    private static Stream<URI> reservedCallbacks() {
        return Stream.of(HTTPS_CALLBACK, OPAQUE_CALLBACK).flatMap(base ->
                Stream.of("code", "state", "error", "error_description", "error_uri",
                                "%63ode", "%73tate", "%65rror", "error%5Fdescription", "error%5Furi")
                        .map(parameter -> URI.create(base + QUERY_SEPARATOR + parameter + "=value")));
    }
}
