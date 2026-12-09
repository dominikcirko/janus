package janus.auth.oauth2.token.testdata;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

public final class TokenTestDataFactory {

    public static final String TEST_CLIENT_ID = "test-client-id";
    public static final String TEST_CLIENT_SECRET = "test-client-secret";
    public static final String TEST_CLIENT_SECRET_HASH = "test-client-secret-hash";
    public static final String TEST_CODE = "test-authorization-code";
    public static final String TEST_REDIRECT_URI = "https://client.example.com/callback";
    public static final String TEST_CODE_VERIFIER = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
    public static final String TEST_REFRESH_TOKEN = "test-refresh-token";
    public static final String TEST_SCOPE = "calendar:read";

    private TokenTestDataFactory() {
    }

    public static String basicAuthorization(String clientId, String clientSecret) {
        var credentials = URLEncoder.encode(clientId, StandardCharsets.UTF_8) + ":"
                + URLEncoder.encode(clientSecret, StandardCharsets.UTF_8);
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }
}
