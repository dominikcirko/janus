package janus.common.filters;

import janus.common.exceptionhandler.GlobalExceptionHandler;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.filters.testhelper.AccessTokenAuthenticationFilterTestConfig;
import janus.common.filters.testhelper.AccessTokenFilterTestEndpoints;
import janus.common.security.token.AccessTokenVerifier;
import janus.common.security.token.exception.InvalidAccessTokenException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static janus.common.filters.AccessTokenAuthenticationFilter.VERIFIED_ACCESS_TOKEN_ATTRIBUTE;
import static janus.common.filters.testhelper.AccessTokenFilterTestEndpoints.CONTROLLER_ERROR_ENDPOINT;
import static janus.common.filters.testhelper.AccessTokenFilterTestEndpoints.VERIFIED_TOKEN_ENDPOINT;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_AUDIENCE;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_CLIENT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_ISSUER;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_SUBJECT;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.createVerifiedAccessToken;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(AccessTokenFilterTestEndpoints.class)
@Import({AccessTokenAuthenticationFilterTestConfig.class, GlobalExceptionHandler.class})
public class AccessTokenAuthenticationFilterIntegrationTest {

    private static final String BEARER_PREFIX = "Bearer ";
    private static final String BEARER_SCHEME = "Bearer";
    private static final String INVALID_ACCESS_TOKEN_CODE = "INVALID_ACCESS_TOKEN";
    private static final String INVALID_SIGNATURE_MESSAGE = "Invalid JWT signature";

    private static final String TEST_ACCESS_TOKEN = "test-access-token";
    private static final String SUCCESS_PATH = "$.success";
    private static final String ERROR_CODE_PATH = "$.error.errorCode";
    private static final String ERROR_MESSAGE_PATH = "$.error.message";
    private static final String ERROR_STATUS_CODE_PATH = "$.error.statusCode";
    private static final String REQUEST_PATH = "$.path";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AccessTokenVerifier accessTokenVerifierMock;

    @Test
    void testWhenTokenVerified_thenControllerReceivesVerifiedClaims() throws Exception {
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(createVerifiedAccessToken());

        mockMvc.perform(get(VERIFIED_TOKEN_ENDPOINT).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath("$.issuer").value(TEST_ISSUER))
                .andExpect(jsonPath("$.subject").value(TEST_SUBJECT))
                .andExpect(jsonPath("$.tenantId").value(TEST_TENANT_ID.toString()))
                .andExpect(jsonPath("$.clientId").value(TEST_CLIENT_ID))
                .andExpect(jsonPath("$.audiences").value(containsInAnyOrder(TEST_AUDIENCE)))
                .andExpect(jsonPath("$.scopes").value(containsInAnyOrder("users:read", "users:write")))
                .andExpect(request().attribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, nullValue()));
    }

    @Test
    void testWhenAuthorizationMissing_thenReturnUnauthorizedWithBearerChallenge() throws Exception {
        mockMvc.perform(get(VERIFIED_TOKEN_ENDPOINT))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, BEARER_SCHEME))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath(SUCCESS_PATH).value(false))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_ACCESS_TOKEN_CODE))
                .andExpect(jsonPath(ERROR_MESSAGE_PATH).value("Bearer access token is required"))
                .andExpect(jsonPath(ERROR_STATUS_CODE_PATH).value(HttpStatus.UNAUTHORIZED.value()))
                .andExpect(jsonPath(REQUEST_PATH).value(VERIFIED_TOKEN_ENDPOINT));

        verifyNoInteractions(accessTokenVerifierMock);
    }

    @Test
    void testWhenAuthorizationHeadersDuplicated_thenReturnUnauthorized() throws Exception {
        mockMvc.perform(get(VERIFIED_TOKEN_ENDPOINT)
                        .header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN, "Bearer another-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, BEARER_SCHEME))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_ACCESS_TOKEN_CODE))
                .andExpect(jsonPath(ERROR_MESSAGE_PATH).value("Only one Authorization header is allowed"));

        verifyNoInteractions(accessTokenVerifierMock);
    }

    @Test
    void testWhenVerificationRejectsToken_thenReturnUnauthorizedWithBearerChallenge() throws Exception {
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN))
                .thenThrow(new InvalidAccessTokenException(INVALID_SIGNATURE_MESSAGE));

        mockMvc.perform(get(VERIFIED_TOKEN_ENDPOINT).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, BEARER_SCHEME))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_ACCESS_TOKEN_CODE))
                .andExpect(jsonPath(ERROR_MESSAGE_PATH).value(INVALID_SIGNATURE_MESSAGE))
                .andExpect(request().attribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, nullValue()));
    }

    @Test
    void testWhenVerificationServiceFails_thenReturnBadGatewayWithoutBearerChallenge() throws Exception {
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN))
                .thenThrow(new InvalidServiceResponseException("Issuer service unavailable"));

        mockMvc.perform(get(VERIFIED_TOKEN_ENDPOINT).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isBadGateway())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(ERROR_CODE_PATH).value("INVALID_SERVICE_RESPONSE"))
                .andExpect(jsonPath(ERROR_STATUS_CODE_PATH).value(HttpStatus.BAD_GATEWAY.value()))
                .andExpect(request().attribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, nullValue()));
    }

    @Test
    void testWhenControllerRejectsRequest_thenUseMvcErrorHandlingAndRemoveToken() throws Exception {
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(createVerifiedAccessToken());

        mockMvc.perform(get(CONTROLLER_ERROR_ENDPOINT).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(ERROR_CODE_PATH).value("INVALID_REQUEST"))
                .andExpect(jsonPath(ERROR_MESSAGE_PATH).value("Controller rejected request"))
                .andExpect(request().attribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, nullValue()));
    }
}
