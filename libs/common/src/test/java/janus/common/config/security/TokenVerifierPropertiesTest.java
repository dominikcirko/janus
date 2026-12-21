package janus.common.config.security;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class TokenVerifierPropertiesTest {

    private static final String TEST_AUDIENCE = "janus-api";
    private static final String TEST_SERVICE_TOKEN = "test-service-token";
    private static final String HTTP_SERVICE_URL = "http://tenancy.example.com";
    private static final String HTTPS_SERVICE_URL = "https://tenancy.example.com";
    private static final URI TEST_SERVICE_URL = URI.create(HTTPS_SERVICE_URL);
    private static final List<String> TEST_PROTECTED_PATHS = List.of("/api/*", "/admin/*");
    private static final String OTHER_PROTECTED_PATH = "/other/*";
    private static final String SPACE = " ";
    private static final String TAB = "\t";
    private static final String NEWLINE = "\n";
    private static final String EM_SPACE = "\u2003";
    private static final String AUDIENCE_REQUIRED_MESSAGE = "janus.security.audience must be configured";
    private static final String INVALID_SERVICE_URL_MESSAGE =
            "janus.security.tenant-issuer-service-url must be an absolute HTTP or HTTPS URL";
    private static final String SERVICE_TOKEN_REQUIRED_MESSAGE =
            "janus.security.tenant-issuer-service-token must be configured";
    private static final String PROTECTED_PATHS_REQUIRED_MESSAGE = "janus.security.protected-paths must be configured";

    @ParameterizedTest
    @MethodSource("blankValues")
    void testWhenAudienceMissingOrBlank_thenRejectConfiguration(String audience) {
        var exception = assertThrows(InvalidConfigurationException.class,
                () -> new TokenVerifierProperties(audience, TEST_SERVICE_URL,
                        TEST_SERVICE_TOKEN, TEST_PROTECTED_PATHS));

        assertEquals(AUDIENCE_REQUIRED_MESSAGE, exception.getMessage());
    }

    @ParameterizedTest
    @MethodSource("invalidServiceUrls")
    void testWhenServiceUrlMissingOrNotAbsoluteHttp_thenRejectConfiguration(URI serviceUrl) {
        var exception = assertThrows(InvalidConfigurationException.class,
                () -> new TokenVerifierProperties(TEST_AUDIENCE, serviceUrl,
                        TEST_SERVICE_TOKEN, TEST_PROTECTED_PATHS));

        assertEquals(INVALID_SERVICE_URL_MESSAGE, exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {HTTP_SERVICE_URL, HTTPS_SERVICE_URL,
            "HTTP://tenancy.example.com", "HTTPS://tenancy.example.com"})
    void testWhenServiceUrlIsAbsoluteHttpOrHttps_thenAcceptConfiguration(String serviceUrl) {
        assertDoesNotThrow(() -> new TokenVerifierProperties(TEST_AUDIENCE, URI.create(serviceUrl),
                TEST_SERVICE_TOKEN, TEST_PROTECTED_PATHS));
    }

    @ParameterizedTest
    @MethodSource("blankValues")
    void testWhenServiceTokenMissingOrBlank_thenRejectConfiguration(String serviceToken) {
        var exception = assertThrows(InvalidConfigurationException.class,
                () -> new TokenVerifierProperties(TEST_AUDIENCE, TEST_SERVICE_URL,
                        serviceToken, TEST_PROTECTED_PATHS));

        assertEquals(SERVICE_TOKEN_REQUIRED_MESSAGE, exception.getMessage());
    }

    @ParameterizedTest
    @ValueSource(strings = {TEST_SERVICE_TOKEN, SPACE + TEST_SERVICE_TOKEN + SPACE,
            TAB + TEST_SERVICE_TOKEN + NEWLINE, EM_SPACE + TEST_SERVICE_TOKEN + EM_SPACE})
    void testWhenServiceTokenHasSurroundingWhitespace_thenKeepOnlyToken(String serviceToken) {
        var properties = new TokenVerifierProperties(TEST_AUDIENCE, TEST_SERVICE_URL,
                serviceToken, TEST_PROTECTED_PATHS);

        assertEquals(TEST_SERVICE_TOKEN, properties.tenantIssuerServiceToken());
    }

    @ParameterizedTest
    @NullAndEmptySource
    void testWhenProtectedPathsMissingOrEmpty_thenRejectConfiguration(List<String> protectedPaths) {
        var exception = assertThrows(InvalidConfigurationException.class,
                () -> new TokenVerifierProperties(TEST_AUDIENCE, TEST_SERVICE_URL,
                        TEST_SERVICE_TOKEN, protectedPaths));

        assertEquals(PROTECTED_PATHS_REQUIRED_MESSAGE, exception.getMessage());
    }

    @ParameterizedTest
    @MethodSource("blankValues")
    void testWhenAnyProtectedPathMissingOrBlank_thenRejectConfiguration(String path) {
        var protectedPaths = new ArrayList<>(TEST_PROTECTED_PATHS);
        protectedPaths.add(path);

        var exception = assertThrows(InvalidConfigurationException.class,
                () -> new TokenVerifierProperties(TEST_AUDIENCE, TEST_SERVICE_URL,
                        TEST_SERVICE_TOKEN, protectedPaths));

        assertEquals("Protected paths must not be blank", exception.getMessage());
    }

    @Test
    void testWhenProtectedPathsSupplied_thenKeepImmutableSnapshot() {
        var protectedPaths = new ArrayList<>(TEST_PROTECTED_PATHS);
        var properties = new TokenVerifierProperties(TEST_AUDIENCE, TEST_SERVICE_URL,
                TEST_SERVICE_TOKEN, protectedPaths);

        protectedPaths.clear();

        assertEquals(TEST_PROTECTED_PATHS, properties.protectedPaths());
        var configuredPaths = properties.protectedPaths();
        assertThrows(UnsupportedOperationException.class,
                () -> configuredPaths.add(OTHER_PROTECTED_PATH));
        assertEquals(TEST_PROTECTED_PATHS, properties.protectedPaths());
    }

    private static Stream<String> blankValues() {
        return Stream.of(null, "", SPACE, TAB, NEWLINE, EM_SPACE);
    }

    private static Stream<URI> invalidServiceUrls() {
        return Stream.of(null,
                URI.create("/internal/tenants"),
                URI.create("//tenancy.example.com"),
                URI.create("https:tenancy.example.com"),
                URI.create("https:///internal/tenants"),
                URI.create("ftp://tenancy.example.com"));
    }
}
