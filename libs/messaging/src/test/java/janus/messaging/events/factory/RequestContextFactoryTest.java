package janus.messaging.events.factory;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class RequestContextFactoryTest {

    private static final String REMOTE_ADDRESS = "192.0.2.10";
    private static final String FORWARDED_ADDRESS = "198.51.100.20";
    private static final String FORWARDED_FOR_HEADER = "X-Forwarded-For";
    private static final String USER_AGENT = "Janus test client";
    private static final String AGENT_CHARACTER = "a";
    private static final String AGENT_SUFFIX = "extra characters";
    private static final int MAX_USER_AGENT_LENGTH = 512;
    private static final List<String> MISSING_VALUES = Arrays.asList(null, "", " \t");

    private final RequestContextFactory factory = new RequestContextFactory();

    @Test
    void testWhenForwardedAddressSupplied_thenUseServletAddressAndCaptureUserAgent() {
        var request = new MockHttpServletRequest();
        request.setRemoteAddr(REMOTE_ADDRESS);
        request.addHeader(FORWARDED_FOR_HEADER, FORWARDED_ADDRESS);
        request.addHeader(HttpHeaders.USER_AGENT, USER_AGENT);

        var context = factory.create(request);

        assertEquals(REMOTE_ADDRESS, context.getIpAddress());
        assertEquals(USER_AGENT, context.getUserAgent());
    }

    @ParameterizedTest
    @FieldSource("MISSING_VALUES")
    void testWhenMetadataMissingOrBlank_thenLeaveFieldsAbsent(String value) {
        var request = new MockHttpServletRequest();
        request.setRemoteAddr(value);
        if (value != null) {
            request.addHeader(HttpHeaders.USER_AGENT, value);
        }

        var context = factory.create(request);

        assertFalse(context.hasIpAddress());
        assertFalse(context.hasUserAgent());
    }

    @Test
    void testWhenUserAgentTooLong_thenRetainOnlyAllowedPrefix() {
        var request = new MockHttpServletRequest();
        var prefix = AGENT_CHARACTER.repeat(MAX_USER_AGENT_LENGTH);
        request.addHeader(HttpHeaders.USER_AGENT, prefix + AGENT_SUFFIX);

        var context = factory.create(request);

        assertEquals(prefix, context.getUserAgent());
    }
}
