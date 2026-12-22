package janus.auth.oauth2.token.adapter.in.web;

import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.token.application.port.usecase.model.TokenInput;
import janus.auth.oauth2.token.application.port.usecase.model.TokenRevocationInput;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.auth.oauth2.token.domain.exception.TokenException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.LinkedMultiValueMap;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.stream.Stream;

import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CLIENT_ID;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CLIENT_SECRET;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CODE;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CODE_VERIFIER;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_REDIRECT_URI;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_REFRESH_TOKEN;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_SCOPE;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.basicAuthorization;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class TokenRequestReaderTest {

    private static final String GRANT_TYPE = "grant_type";
    private static final String CODE = "code";
    private static final String REDIRECT_URI = "redirect_uri";
    private static final String CODE_VERIFIER = "code_verifier";
    private static final String CLIENT_ID = "client_id";
    private static final String CLIENT_SECRET = "client_secret";
    private static final String REFRESH_TOKEN = "refresh_token";
    private static final String SCOPE = "scope";
    private static final String TOKEN = "token";
    private static final String TOKEN_TYPE_HINT = "token_type_hint";
    private static final String BASIC_PREFIX = "Basic ";
    private static final String DUPLICATE_VALUE = "repeated-value";
    private static final String SPACE = " ";

    private final TokenRequestReader reader = new TokenRequestReader();

    @Test
    void testWhenPublicAuthorizationCodeRequestReceived_thenReadAllGrantFields() {
        var parameters = new LinkedMultiValueMap<String, String>();
        parameters.add(GRANT_TYPE, GrantType.AUTHORIZATION_CODE.value());
        parameters.add(CODE, TEST_CODE);
        parameters.add(REDIRECT_URI, TEST_REDIRECT_URI);
        parameters.add(CODE_VERIFIER, TEST_CODE_VERIFIER);
        parameters.add(CLIENT_ID, TEST_CLIENT_ID);

        var result = reader.read(parameters, List.of());

        assertEquals(new TokenInput(GrantType.AUTHORIZATION_CODE.value(), TEST_CODE, TEST_REDIRECT_URI,
                TEST_CODE_VERIFIER, TEST_CLIENT_ID, null, ClientAuthenticationMethod.NONE, null, null), result);
    }

    @Test
    void testWhenConfidentialRefreshRequestReceived_thenReadBasicCredentialsAndRefreshFields() {
        var parameters = new LinkedMultiValueMap<String, String>();
        parameters.add(GRANT_TYPE, GrantType.REFRESH_TOKEN.value());
        parameters.add(REFRESH_TOKEN, TEST_REFRESH_TOKEN);
        parameters.add(SCOPE, TEST_SCOPE);

        var result = reader.read(parameters, List.of(basicAuthorization(TEST_CLIENT_ID, TEST_CLIENT_SECRET)));

        assertEquals(new TokenInput(GrantType.REFRESH_TOKEN.value(), null, null, null,
                TEST_CLIENT_ID, TEST_CLIENT_SECRET, ClientAuthenticationMethod.CLIENT_SECRET_BASIC,
                TEST_REFRESH_TOKEN, TEST_SCOPE), result);
    }

    @Test
    void testWhenRevocationRequested_thenReadTokenHintAndBasicCredentials() {
        var parameters = new LinkedMultiValueMap<String, String>();
        parameters.add(TOKEN, TEST_REFRESH_TOKEN);
        parameters.add(TOKEN_TYPE_HINT, REFRESH_TOKEN);

        var result = reader.readRevocation(parameters, List.of(basicAuthorization(TEST_CLIENT_ID, TEST_CLIENT_SECRET)));

        assertEquals(new TokenRevocationInput(TEST_REFRESH_TOKEN, REFRESH_TOKEN, TEST_CLIENT_ID,
                TEST_CLIENT_SECRET, ClientAuthenticationMethod.CLIENT_SECRET_BASIC), result);
    }

    @Test
    void testWhenBodyAbsent_thenLeaveRequiredFieldValidationToUseCases() {
        assertEquals(new TokenInput(null, null, null, null, null, null, ClientAuthenticationMethod.NONE, null, null),
                reader.read(null, List.of()));
        assertEquals(new TokenRevocationInput(null, null, null, null, ClientAuthenticationMethod.NONE),
                reader.readRevocation(null, List.of()));
    }

    @Test
    void testWhenParametersEmpty_thenTreatValuesAsOmittedForBothEndpoints() {
        var parameters = new LinkedMultiValueMap<String, String>();
        for (var field : List.of(GRANT_TYPE, CODE, REDIRECT_URI, CODE_VERIFIER, CLIENT_ID, CLIENT_SECRET,
                REFRESH_TOKEN, SCOPE, TOKEN, TOKEN_TYPE_HINT)) {
            parameters.add(field, "");
        }

        assertEquals(new TokenInput(null, null, null, null, null, null, ClientAuthenticationMethod.NONE, null, null),
                reader.read(parameters, List.of()));
        assertEquals(new TokenRevocationInput(null, null, null, null, ClientAuthenticationMethod.NONE),
                reader.readRevocation(parameters, List.of()));
    }

    @ParameterizedTest
    @ValueSource(strings = {GRANT_TYPE, CODE, REDIRECT_URI, CODE_VERIFIER, REFRESH_TOKEN, SCOPE, CLIENT_ID, CLIENT_SECRET})
    void testWhenTokenParameterRepeatedEvenWithSameValue_thenRejectRequest(String field) {
        var parameters = new LinkedMultiValueMap<String, String>();
        parameters.add(field, DUPLICATE_VALUE);
        parameters.add(field, DUPLICATE_VALUE);

        var failure = assertThrows(TokenException.class, () -> reader.read(parameters, List.of()));

        assertEquals(TokenError.INVALID_REQUEST.value(), failure.getErrorCode());
    }

    @ParameterizedTest
    @ValueSource(strings = {TOKEN, TOKEN_TYPE_HINT, CLIENT_ID, CLIENT_SECRET})
    void testWhenRevocationParameterRepeated_thenRejectRequest(String field) {
        var parameters = new LinkedMultiValueMap<String, String>();
        parameters.add(field, DUPLICATE_VALUE);
        parameters.add(field, DUPLICATE_VALUE);

        var failure = assertThrows(TokenException.class, () -> reader.readRevocation(parameters, List.of()));

        assertEquals(TokenError.INVALID_REQUEST.value(), failure.getErrorCode());
    }

    @Test
    void testWhenBasicCredentialsContainEncodedSeparators_thenSplitBeforeDecodingAndDecodeOnlyOnce() {
        var encoded = Base64.getEncoder().encodeToString("client%3Aone:secret%252Btwo".getBytes(StandardCharsets.UTF_8));

        var result = reader.read(null, List.of(BASIC_PREFIX + encoded));

        assertEquals("client:one", result.clientId());
        assertEquals("secret%2Btwo", result.clientSecret());
        assertEquals(ClientAuthenticationMethod.CLIENT_SECRET_BASIC, result.authenticationMethod());
    }

    @Test
    void testWhenBasicCredentialsContainSpacesPlusSignsAndUnicode_thenPreserveDecodedValues() {
        var clientId = " client:+ %/č ";
        var secret = " secret:+ %/é ";

        var result = reader.read(null, List.of(basicAuthorization(clientId, secret)));

        assertEquals(clientId, result.clientId());
        assertEquals(secret, result.clientSecret());
    }

    @Test
    void testWhenBasicSchemeUsesMixedCase_thenAcceptCredentials() {
        var authorization = basicAuthorization(TEST_CLIENT_ID, TEST_CLIENT_SECRET).replace(BASIC_PREFIX, "bAsIc ");

        var result = reader.read(null, List.of(authorization));

        assertEquals(TEST_CLIENT_ID, result.clientId());
        assertEquals(TEST_CLIENT_SECRET, result.clientSecret());
    }

    @Test
    void testWhenBasicSecretEmpty_thenKeepBasicMethodAndEmptySecret() {
        var result = reader.read(null, List.of(basicAuthorization(TEST_CLIENT_ID, "")));

        assertEquals("", result.clientSecret());
        assertEquals(ClientAuthenticationMethod.CLIENT_SECRET_BASIC, result.authenticationMethod());
    }

    @ParameterizedTest
    @MethodSource("invalidBasicHeaders")
    void testWhenBasicCredentialsMalformed_thenReturnInvalidClient(String authorization) {
        var headers = List.of(authorization);
        var failure = assertThrows(TokenException.class, () -> reader.read(null, headers));

        assertEquals(TokenError.INVALID_CLIENT.value(), failure.getErrorCode());
    }

    @Test
    void testWhenAuthorizationHeaderRepeated_thenRejectRequest() {
        var authorization = basicAuthorization(TEST_CLIENT_ID, TEST_CLIENT_SECRET);
        var headers = List.of(authorization, authorization);

        var failure = assertThrows(TokenException.class, () -> reader.read(null, headers));

        assertEquals(TokenError.INVALID_REQUEST.value(), failure.getErrorCode());
    }

    @Test
    void testWhenBodyClientIdMatchesBasic_thenAcceptSingleAuthenticationMethod() {
        var parameters = new LinkedMultiValueMap<String, String>();
        parameters.add(CLIENT_ID, TEST_CLIENT_ID);
        parameters.add(CLIENT_SECRET, "");

        var result = reader.read(parameters, List.of(basicAuthorization(TEST_CLIENT_ID, TEST_CLIENT_SECRET)));

        assertEquals(TEST_CLIENT_ID, result.clientId());
        assertEquals(TEST_CLIENT_SECRET, result.clientSecret());
    }

    @Test
    void testWhenBodyClientIdConflictsWithBasic_thenRejectRequest() {
        var parameters = new LinkedMultiValueMap<String, String>();
        parameters.add(CLIENT_ID, "another-client");
        var headers = List.of(basicAuthorization(TEST_CLIENT_ID, TEST_CLIENT_SECRET));

        var failure = assertThrows(TokenException.class,
                () -> reader.read(parameters, headers));

        assertEquals(TokenError.INVALID_REQUEST.value(), failure.getErrorCode());
    }

    @Test
    void testWhenSecretInBodyAndBasic_thenRejectMultipleAuthenticationMethods() {
        var parameters = new LinkedMultiValueMap<String, String>();
        parameters.add(CLIENT_SECRET, TEST_CLIENT_SECRET);

        var headers = List.of(basicAuthorization(TEST_CLIENT_ID, TEST_CLIENT_SECRET));
        var failure = assertThrows(TokenException.class,
                () -> reader.read(parameters, headers));

        assertEquals(TokenError.INVALID_REQUEST.value(), failure.getErrorCode());
    }

    @Test
    void testWhenSecretOnlyInBody_thenRejectUnsupportedAuthenticationMethod() {
        var parameters = new LinkedMultiValueMap<String, String>();
        parameters.add(CLIENT_ID, TEST_CLIENT_ID);
        parameters.add(CLIENT_SECRET, TEST_CLIENT_SECRET);

        var failure = assertThrows(TokenException.class, () -> reader.read(parameters, List.of()));

        assertEquals(TokenError.INVALID_CLIENT.value(), failure.getErrorCode());
    }

    @Test
    void testWhenNonemptyFormValuesContainWhitespace_thenPassThemUnchanged() {
        var parameters = new LinkedMultiValueMap<String, String>();
        parameters.add(CODE, SPACE + TEST_CODE + SPACE);
        parameters.add(CLIENT_ID, SPACE + TEST_CLIENT_ID + SPACE);

        var result = reader.read(parameters, List.of());

        assertEquals(SPACE + TEST_CODE + SPACE, result.code());
        assertEquals(SPACE + TEST_CLIENT_ID + SPACE, result.clientId());
    }

    private static Stream<String> invalidBasicHeaders() {
        var invalidPayloads = Stream.of("missing-separator", ":secret", "client%ZZ:secret", "client:secret%")
                .map(value -> BASIC_PREFIX + Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8)));
        return Stream.concat(Stream.of("Bearer fake-token", "Basic", "Basic !!!"), invalidPayloads);
    }
}
