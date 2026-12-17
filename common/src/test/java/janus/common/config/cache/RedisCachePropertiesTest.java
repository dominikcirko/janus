package janus.common.config.cache;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Duration;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class RedisCachePropertiesTest {

    private static final String TEST_NAMESPACE = "janus-test";
    private static final long MIN_TTL_MILLIS = 1;
    private static final long BOUNDARY_STEP_NANOS = 1;
    private static final Duration MIN_TENANT_ISSUER_TTL = Duration.ofMillis(MIN_TTL_MILLIS);
    private static final String NAMESPACE_REQUIRED_MESSAGE = "janus.cache.namespace must be configured";
    private static final String INVALID_TTL_MESSAGE =
            "janus.cache.tenant-issuer-ttl must be at least one millisecond";

    @ParameterizedTest
    @MethodSource("blankNamespaces")
    void testWhenNamespaceMissingOrBlank_thenRejectConfiguration(String namespace) {
        var exception = assertThrows(InvalidConfigurationException.class,
                () -> new RedisCacheProperties(namespace, MIN_TENANT_ISSUER_TTL));

        assertEquals(NAMESPACE_REQUIRED_MESSAGE, exception.getMessage());
    }

    @ParameterizedTest
    @MethodSource("invalidTtls")
    void testWhenTtlMissingOrBelowMinimum_thenRejectConfiguration(Duration ttl) {
        var exception = assertThrows(InvalidConfigurationException.class,
                () -> new RedisCacheProperties(TEST_NAMESPACE, ttl));

        assertEquals(INVALID_TTL_MESSAGE, exception.getMessage());
    }

    @Test
    void testWhenTtlIsExactlyMinimum_thenAcceptConfiguration() {
        assertDoesNotThrow(() -> new RedisCacheProperties(TEST_NAMESPACE, MIN_TENANT_ISSUER_TTL));
    }

    private static Stream<String> blankNamespaces() {
        return Stream.of(null, "", " ", "\t", "\n", "\u2003");
    }

    private static Stream<Duration> invalidTtls() {
        return Stream.of(null, Duration.ZERO, MIN_TENANT_ISSUER_TTL.negated(),
                MIN_TENANT_ISSUER_TTL.minusNanos(BOUNDARY_STEP_NANOS));
    }
}
