package janus.auth.oauth2.token.testdata;

import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.token.application.port.usecase.model.TokenInput;
import janus.auth.oauth2.token.application.port.usecase.model.TokenRevocationInput;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod.NONE;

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

    public static TokenInput createInputWithGrantType(String grantType) {
        return new TokenInput(grantType, TEST_CODE, TEST_REDIRECT_URI, TEST_CODE_VERIFIER,
                TEST_CLIENT_ID, null, NONE, null, null);
    }

    public static TokenInput createInputWithClientId(String clientId) {
        return new TokenInput(GrantType.AUTHORIZATION_CODE.value(), TEST_CODE, TEST_REDIRECT_URI,
                TEST_CODE_VERIFIER, clientId, null, NONE, null, null);
    }

    public static TokenInput createInputWithCode(String code) {
        return new TokenInput(GrantType.AUTHORIZATION_CODE.value(), code, TEST_REDIRECT_URI,
                TEST_CODE_VERIFIER, TEST_CLIENT_ID, null, NONE, null, null);
    }

    public static TokenInput createInputWithRedirectUri(String redirectUri) {
        return new TokenInput(GrantType.AUTHORIZATION_CODE.value(), TEST_CODE, redirectUri,
                TEST_CODE_VERIFIER, TEST_CLIENT_ID, null, NONE, null, null);
    }

    public static TokenInput createInputWithCodeVerifier(String verifier) {
        return new TokenInput(GrantType.AUTHORIZATION_CODE.value(), TEST_CODE, TEST_REDIRECT_URI,
                verifier, TEST_CLIENT_ID, null, NONE, null, null);
    }

    public static TokenInput createRefreshInputWithToken(String refreshToken) {
        return new TokenInput(GrantType.REFRESH_TOKEN.value(), null, null, null,
                TEST_CLIENT_ID, null, NONE, refreshToken, null);
    }

    public static TokenInput createRefreshInputWithScope(String scope) {
        return new TokenInput(GrantType.REFRESH_TOKEN.value(), null, null, null,
                TEST_CLIENT_ID, null, NONE, TEST_REFRESH_TOKEN, scope);
    }

    public static TokenRevocationInput createRevocationInputWithToken(String token) {
        return new TokenRevocationInput(token, null, TEST_CLIENT_ID, null, NONE);
    }

    public static TokenRevocationInput createRevocationInputWithClientId(String clientId) {
        return new TokenRevocationInput(TEST_REFRESH_TOKEN, null, clientId, null, NONE);
    }

    public static TokenRevocationInput createRevocationInputWithAuthenticationMethod(ClientAuthenticationMethod method) {
        return new TokenRevocationInput(TEST_REFRESH_TOKEN, null, TEST_CLIENT_ID, null, method);
    }

    public static TokenInput createInputWithAuthenticationMethod(ClientAuthenticationMethod method) {
        return new TokenInput(GrantType.AUTHORIZATION_CODE.value(), TEST_CODE, TEST_REDIRECT_URI,
                TEST_CODE_VERIFIER, TEST_CLIENT_ID, null, method, null, null);
    }

    public static String basicAuthorization(String clientId, String clientSecret) {
        var credentials = URLEncoder.encode(clientId, StandardCharsets.UTF_8) + ":"
                + URLEncoder.encode(clientSecret, StandardCharsets.UTF_8);
        return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
    }
}
