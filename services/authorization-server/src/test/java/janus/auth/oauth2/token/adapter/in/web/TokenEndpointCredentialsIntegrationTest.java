package janus.auth.oauth2.token.adapter.in.web;

import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.token.adapter.in.web.dto.TokenErrorResponse;
import janus.auth.oauth2.token.application.port.usecase.TokenExchangeUseCase;
import janus.auth.oauth2.token.application.port.usecase.TokenRevocationUseCase;
import janus.auth.oauth2.token.application.port.usecase.model.TokenInput;
import janus.auth.oauth2.token.application.port.usecase.model.TokenOutput;
import janus.auth.oauth2.token.application.port.usecase.model.TokenRevocationInput;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.auth.oauth2.token.domain.exception.TokenException;
import janus.common.config.web.ExceptionHandlingConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.ObjectMapper;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CLIENT_ID;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CLIENT_SECRET;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CODE;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_CODE_VERIFIER;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_REDIRECT_URI;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_REFRESH_TOKEN;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.TEST_SCOPE;
import static janus.auth.oauth2.token.testdata.TokenTestDataFactory.basicAuthorization;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({TokenController.class, TokenRevocationController.class})
@Import({TokenRequestReader.class, TokenExceptionHandler.class, ExceptionHandlingConfig.class})
public class TokenEndpointCredentialsIntegrationTest {

    private static final String AUTHORIZATION = basicAuthorization(TEST_CLIENT_ID, TEST_CLIENT_SECRET);
    private static final String GRANT_TYPE_FORM_PREFIX = "grant_type=";
    private static final String PARAMETER_SEPARATOR = "&";
    private static final String CLIENT_ID_FORM = "client_id=" + TEST_CLIENT_ID;
    private static final String CLIENT_SECRET_FORM = "client_secret=" + TEST_CLIENT_SECRET;
    private static final String AUTHORIZATION_CODE_FORM = GRANT_TYPE_FORM_PREFIX + GrantType.AUTHORIZATION_CODE.value()
            + "&code=" + TEST_CODE + "&redirect_uri=" + URLEncoder.encode(TEST_REDIRECT_URI, StandardCharsets.UTF_8)
            + "&code_verifier=" + TEST_CODE_VERIFIER;
    private static final String REFRESH_FORM = GRANT_TYPE_FORM_PREFIX + GrantType.REFRESH_TOKEN.value()
            + "&refresh_token=" + TEST_REFRESH_TOKEN + PARAMETER_SEPARATOR + CLIENT_ID_FORM
            + "&scope=" + URLEncoder.encode(TEST_SCOPE, StandardCharsets.UTF_8);
    private static final String REVOCATION_FORM = "token=" + TEST_REFRESH_TOKEN + "&token_type_hint=refresh_token";
    private static final String NO_STORE = "no-store";
    private static final String NO_CACHE = "no-cache";
    private static final String BASIC_SCHEME = "Basic";
    private static final String TOKEN_TYPE = "Bearer";
    private static final String TEST_ACCESS_TOKEN = "test-access-token";
    private static final String OTHER_SCOPE = "calendar:write";
    private static final String SPACE = " ";
    private static final int ACCESS_TOKEN_LIFETIME_SECONDS = 900;
    private static final String ACCESS_TOKEN_PATH = "$.access_token";
    private static final String TOKEN_TYPE_PATH = "$.token_type";
    private static final String EXPIRY_PATH = "$.expires_in";
    private static final String REFRESH_TOKEN_PATH = "$.refresh_token";
    private static final String ERROR_PATH = "$.error";
    private static final String ERROR_DESCRIPTION_PATH = "$.error_description";
    private static final String REJECTION_MESSAGE = "Token request was rejected";
    private static final String INTERNAL_FAILURE_MESSAGE = "Private credential backend failure";
    private static final String SERVER_ERROR_CODE = "server_error";
    private static final String SERVER_ERROR_MESSAGE = "Could not process the token request";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private TokenExchangeUseCase tokenExchangeUseCaseMock;
    @MockitoBean
    private TokenRevocationUseCase revocationUseCaseMock;

    @Test
    void testWhenBasicCodeRequestReceived_thenDecodeFormAndCredentialsAndReturnTokenResponse() throws Exception {
        var input = new TokenInput(GrantType.AUTHORIZATION_CODE.value(), TEST_CODE, TEST_REDIRECT_URI,
                TEST_CODE_VERIFIER, TEST_CLIENT_ID, TEST_CLIENT_SECRET,
                ClientAuthenticationMethod.CLIENT_SECRET_BASIC, null, null);
        var scopes = Set.of(TEST_SCOPE, OTHER_SCOPE);
        when(tokenExchangeUseCaseMock.exchange(input)).thenReturn(new TokenOutput(TEST_ACCESS_TOKEN, TOKEN_TYPE,
                ACCESS_TOKEN_LIFETIME_SECONDS, scopes, TEST_REFRESH_TOKEN));

        var result = mockMvc.perform(post(TokenController.PATH).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION).content(AUTHORIZATION_CODE_FORM))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().string(HttpHeaders.PRAGMA, NO_CACHE))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(ACCESS_TOKEN_PATH).value(TEST_ACCESS_TOKEN))
                .andExpect(jsonPath(TOKEN_TYPE_PATH).value(TOKEN_TYPE))
                .andExpect(jsonPath(EXPIRY_PATH).value(ACCESS_TOKEN_LIFETIME_SECONDS))
                .andExpect(jsonPath(REFRESH_TOKEN_PATH).value(TEST_REFRESH_TOKEN))
                .andReturn();

        var body = objectMapper.readTree(result.getResponse().getContentAsString());
        assertEquals(scopes, Set.of(body.get("scope").stringValue().split(SPACE)));
        verify(tokenExchangeUseCaseMock).exchange(input);
        verifyNoInteractions(revocationUseCaseMock);
    }

    @Test
    void testWhenPublicRefreshRequestReceived_thenForwardWithoutSecretAndOmitAbsentRefreshToken() throws Exception {
        var input = new TokenInput(GrantType.REFRESH_TOKEN.value(), null, null, null, TEST_CLIENT_ID, null,
                ClientAuthenticationMethod.NONE, TEST_REFRESH_TOKEN, TEST_SCOPE);
        when(tokenExchangeUseCaseMock.exchange(input)).thenReturn(new TokenOutput(TEST_ACCESS_TOKEN, TOKEN_TYPE,
                ACCESS_TOKEN_LIFETIME_SECONDS, Set.of(TEST_SCOPE), null));

        mockMvc.perform(post(TokenController.PATH).contentType(MediaType.APPLICATION_FORM_URLENCODED).content(REFRESH_FORM))
                .andExpect(status().isOk())
                .andExpect(jsonPath(ACCESS_TOKEN_PATH).value(TEST_ACCESS_TOKEN))
                .andExpect(jsonPath(REFRESH_TOKEN_PATH).doesNotExist());

        verify(tokenExchangeUseCaseMock).exchange(input);
        verifyNoInteractions(revocationUseCaseMock);
    }

    @Test
    void testWhenBasicRevocationRequestReceived_thenForwardTokenAndReturnEmptySuccess() throws Exception {
        var input = new TokenRevocationInput(TEST_REFRESH_TOKEN, GrantType.REFRESH_TOKEN.value(), TEST_CLIENT_ID,
                TEST_CLIENT_SECRET, ClientAuthenticationMethod.CLIENT_SECRET_BASIC);

        mockMvc.perform(post(TokenRevocationController.PATH).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION).content(REVOCATION_FORM))
                .andExpect(status().isOk())
                .andExpect(content().string(""))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().string(HttpHeaders.PRAGMA, NO_CACHE));

        verify(revocationUseCaseMock).revoke(input);
        verifyNoInteractions(tokenExchangeUseCaseMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {TokenController.PATH, TokenRevocationController.PATH})
    void testWhenAuthorizationHeaderRepeated_thenRejectBeforeUseCase(String path) throws Exception {
        assertRejectedBeforeUseCase(post(path).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION, AUTHORIZATION)
                .content(CLIENT_ID_FORM), HttpStatus.BAD_REQUEST, TokenError.INVALID_REQUEST);
    }

    @ParameterizedTest
    @ValueSource(strings = {TokenController.PATH, TokenRevocationController.PATH})
    void testWhenBasicMalformed_thenReturnChallengeBeforeUseCase(String path) throws Exception {
        assertRejectedBeforeUseCase(post(path).header(HttpHeaders.AUTHORIZATION, BASIC_SCHEME + " !!!")
                .content(CLIENT_ID_FORM), HttpStatus.UNAUTHORIZED, TokenError.INVALID_CLIENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {TokenController.PATH, TokenRevocationController.PATH})
    void testWhenBodyAndBasicBothSupplySecret_thenRejectBeforeUseCase(String path) throws Exception {
        assertRejectedBeforeUseCase(post(path).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION)
                .content(CLIENT_SECRET_FORM), HttpStatus.BAD_REQUEST, TokenError.INVALID_REQUEST);
    }

    @ParameterizedTest
    @ValueSource(strings = {TokenController.PATH, TokenRevocationController.PATH})
    void testWhenSecretSentOnlyInBody_thenRejectBeforeUseCase(String path) throws Exception {
        assertRejectedBeforeUseCase(post(path).content(CLIENT_SECRET_FORM),
                HttpStatus.UNAUTHORIZED, TokenError.INVALID_CLIENT);
    }

    @ParameterizedTest
    @ValueSource(strings = {TokenController.PATH, TokenRevocationController.PATH})
    void testWhenFormParameterRepeated_thenRejectBeforeUseCase(String path) throws Exception {
        assertRejectedBeforeUseCase(post(path).content(CLIENT_ID_FORM + PARAMETER_SEPARATOR + CLIENT_ID_FORM),
                HttpStatus.BAD_REQUEST, TokenError.INVALID_REQUEST);
    }

    @ParameterizedTest
    @ValueSource(strings = {TokenController.PATH, TokenRevocationController.PATH})
    void testWhenFormPercentEncodingMalformed_thenRejectBeforeUseCase(String path) throws Exception {
        // A query string keeps Spring from rebuilding this malformed body from MockMvc's parameter map.
        assertRejectedBeforeUseCase(post(path).queryParam("source", "test").content("token=%ZZ"),
                HttpStatus.BAD_REQUEST, TokenError.INVALID_REQUEST);
    }

    @Test
    void testWhenGrantTypeHasNoEqualsSign_thenTreatAsOmittedAndReturnBadRequest() throws Exception {
        var input = new TokenInput(null, null, null, null, null, null, ClientAuthenticationMethod.NONE, null, null);
        when(tokenExchangeUseCaseMock.exchange(input)).thenThrow(new TokenException(TokenError.INVALID_REQUEST, REJECTION_MESSAGE));

        mockMvc.perform(post(TokenController.PATH).contentType(MediaType.APPLICATION_FORM_URLENCODED).content("grant_type"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_PATH).value(TokenError.INVALID_REQUEST.value()));

        verify(tokenExchangeUseCaseMock).exchange(input);
        verifyNoInteractions(revocationUseCaseMock);
    }

    @Test
    void testWhenRevocationTokenHasNoEqualsSign_thenTreatAsOmittedAndReturnBadRequest() throws Exception {
        var input = new TokenRevocationInput(null, null, null, null, ClientAuthenticationMethod.NONE);
        doThrow(new TokenException(TokenError.INVALID_REQUEST, REJECTION_MESSAGE)).when(revocationUseCaseMock).revoke(input);

        mockMvc.perform(post(TokenRevocationController.PATH).contentType(MediaType.APPLICATION_FORM_URLENCODED).content("token"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_PATH).value(TokenError.INVALID_REQUEST.value()));

        verify(revocationUseCaseMock).revoke(input);
        verifyNoInteractions(tokenExchangeUseCaseMock);
    }

    @ParameterizedTest
    @EnumSource(TokenError.class)
    void testWhenExchangeRejectsRequest_thenReturnOAuthErrorAndChallengeOnlyForInvalidClient(TokenError error)
            throws Exception {
        when(tokenExchangeUseCaseMock.exchange(any(TokenInput.class))).thenThrow(new TokenException(error, REJECTION_MESSAGE));
        var expectedStatus = error == TokenError.INVALID_CLIENT ? HttpStatus.UNAUTHORIZED : HttpStatus.BAD_REQUEST;

        var result = mockMvc.perform(post(TokenController.PATH).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION).content(AUTHORIZATION_CODE_FORM))
                .andExpect(status().is(expectedStatus.value()))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().string(HttpHeaders.PRAGMA, NO_CACHE))
                .andExpect(content().json(objectMapper.writeValueAsString(new TokenErrorResponse(error.value(), REJECTION_MESSAGE)),
                        JsonCompareMode.STRICT))
                .andReturn();

        assertEquals(error == TokenError.INVALID_CLIENT ? BASIC_SCHEME : null,
                result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE));
        verifyNoInteractions(revocationUseCaseMock);
    }

    @Test
    void testWhenTokenBackendFails_thenReturnSanitizedOAuthServerError() throws Exception {
        when(tokenExchangeUseCaseMock.exchange(any(TokenInput.class))).thenThrow(new IllegalStateException(INTERNAL_FAILURE_MESSAGE));

        mockMvc.perform(post(TokenController.PATH).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION).content(AUTHORIZATION_CODE_FORM))
                .andExpect(status().isInternalServerError())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().string(HttpHeaders.PRAGMA, NO_CACHE))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(ERROR_PATH).value(SERVER_ERROR_CODE))
                .andExpect(jsonPath(ERROR_DESCRIPTION_PATH).value(SERVER_ERROR_MESSAGE))
                .andExpect(content().string(not(containsString(INTERNAL_FAILURE_MESSAGE))))
                .andExpect(content().string(not(containsString(TEST_CLIENT_SECRET))));
    }

    @Test
    void testWhenRevocationBackendFails_thenUseSameSanitizedOAuthErrorFormat() throws Exception {
        doThrow(new IllegalStateException(INTERNAL_FAILURE_MESSAGE)).when(revocationUseCaseMock).revoke(any(TokenRevocationInput.class));

        mockMvc.perform(post(TokenRevocationController.PATH).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION).content(REVOCATION_FORM))
                .andExpect(status().isInternalServerError())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().string(HttpHeaders.PRAGMA, NO_CACHE))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(ERROR_PATH).value(SERVER_ERROR_CODE))
                .andExpect(jsonPath(ERROR_DESCRIPTION_PATH).value(SERVER_ERROR_MESSAGE))
                .andExpect(content().string(not(containsString(INTERNAL_FAILURE_MESSAGE))));
    }

    @Test
    void testWhenBodiesAbsent_thenPassEmptyInputsToUseCaseValidation() throws Exception {
        var tokenInput = new TokenInput(null, null, null, null, null, null, ClientAuthenticationMethod.NONE, null, null);
        var revocationInput = new TokenRevocationInput(null, null, null, null, ClientAuthenticationMethod.NONE);
        when(tokenExchangeUseCaseMock.exchange(tokenInput)).thenThrow(new TokenException(TokenError.INVALID_REQUEST, REJECTION_MESSAGE));
        doThrow(new TokenException(TokenError.INVALID_REQUEST, REJECTION_MESSAGE)).when(revocationUseCaseMock).revoke(revocationInput);

        mockMvc.perform(post(TokenController.PATH).contentType(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_PATH).value(TokenError.INVALID_REQUEST.value()));
        mockMvc.perform(post(TokenRevocationController.PATH).contentType(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_PATH).value(TokenError.INVALID_REQUEST.value()));

        verify(tokenExchangeUseCaseMock).exchange(tokenInput);
        verify(revocationUseCaseMock).revoke(revocationInput);
    }

    private void assertRejectedBeforeUseCase(MockHttpServletRequestBuilder request, HttpStatus expectedStatus,
                                             TokenError error) throws Exception {
        var result = mockMvc.perform(request.contentType(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(status().is(expectedStatus.value()))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().string(HttpHeaders.PRAGMA, NO_CACHE))
                .andExpect(jsonPath(ERROR_PATH).value(error.value()))
                .andExpect(jsonPath(ERROR_DESCRIPTION_PATH).isNotEmpty())
                .andExpect(content().string(not(containsString(TEST_CLIENT_SECRET))))
                .andReturn();

        if (expectedStatus == HttpStatus.UNAUTHORIZED) {
            assertEquals(BASIC_SCHEME, result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE));
        } else {
            assertNull(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE));
        }
        verifyNoInteractions(tokenExchangeUseCaseMock, revocationUseCaseMock);
    }
}
