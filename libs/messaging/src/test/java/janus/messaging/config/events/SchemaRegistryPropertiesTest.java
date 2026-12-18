package janus.messaging.config.events;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;

import java.net.URI;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SchemaRegistryPropertiesTest {

    private static final List<URI> INVALID_URLS = Arrays.asList(null,
            URI.create("/apis/registry/v3"),
            URI.create("file:///registry"),
            URI.create("ftp://registry.example/apis/registry/v3"),
            URI.create("https://user:password@registry.example/apis/registry/v3"),
            URI.create("https://registry.example/apis/registry/v3?token=value"),
            URI.create("https://registry.example/apis/registry/v3#fragment"));
    private static final List<URI> VALID_URLS = List.of(
            URI.create("http://localhost:8083/apis/registry/v3"),
            URI.create("https://registry.example/apis/registry/v3"));

    @ParameterizedTest
    @FieldSource("INVALID_URLS")
    void testWhenRegistryUrlInvalidOrContainsCredentials_thenRejectConfiguration(URI url) {
        assertThrows(InvalidConfigurationException.class, () -> new SchemaRegistryProperties(url));
    }

    @ParameterizedTest
    @FieldSource("VALID_URLS")
    void testWhenRegistryUrlAbsoluteAndHttp_thenAcceptConfiguration(URI url) {
        assertDoesNotThrow(() -> new SchemaRegistryProperties(url));
    }
}
