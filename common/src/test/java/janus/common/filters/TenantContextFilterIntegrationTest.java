package janus.common.filters;

import janus.common.TenantContext;
import janus.common.exceptionhandler.GlobalExceptionHandler;
import janus.common.filters.testhelper.TenantContextFilterTestConfig;
import janus.common.filters.testhelper.TenantContextFilterTestEndpoints;
import janus.common.security.token.AccessTokenVerifier;
import janus.common.security.token.VerifiedAccessToken;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.stream.Stream;

import static janus.common.filters.AccessTokenAuthenticationFilter.VERIFIED_ACCESS_TOKEN_ATTRIBUTE;
import static janus.common.filters.testhelper.TenantContextFilterTestEndpoints.CONTROLLER_ERROR_ENDPOINT;
import static janus.common.filters.testhelper.TenantContextFilterTestEndpoints.ERROR_MESSAGE_TEMPLATE;
import static janus.common.filters.testhelper.TenantContextFilterTestEndpoints.TENANT_ENDPOINT;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.OTHER_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.createVerifiedAccessToken;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TenantContextFilterTestEndpoints.class)
@Import({TenantContextFilterTestConfig.class, GlobalExceptionHandler.class})
public class TenantContextFilterIntegrationTest {

    private static final String TEST_ACCESS_TOKEN = "test-access-token";
    private static final String OTHER_ACCESS_TOKEN = "other-access-token";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String TENANT_ID_PATH = "$";
    private static final String ERROR_CODE_PATH = "$.error.errorCode";
    private static final String ERROR_MESSAGE_PATH = "$.error.message";
    private static final String ERROR_STATUS_CODE_PATH = "$.error.statusCode";
    private static final String MISSING_TENANT_MESSAGE =
            "TenantContextFilter requires a verified tenant from the authentication filter";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AccessTokenVerifier accessTokenVerifierMock;

    @Test
    void testWhenTokenVerified_thenControllerUsesVerifiedTenant() throws Exception {
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(createVerifiedAccessToken());

        mockMvc.perform(get(TENANT_ENDPOINT).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath(TENANT_ID_PATH).value(TEST_TENANT_ID.toString()))
                .andExpect(request().attribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, nullValue()));

        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenRequestsUseDifferentTokens_thenControllerUsesEachTenant() throws Exception {
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(createVerifiedAccessToken());
        when(accessTokenVerifierMock.verify(OTHER_ACCESS_TOKEN)).thenReturn(createVerifiedAccessToken(OTHER_TENANT_ID));

        mockMvc.perform(get(TENANT_ENDPOINT).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath(TENANT_ID_PATH).value(TEST_TENANT_ID.toString()));
        assertFalse(TenantContext.isBound());

        mockMvc.perform(get(TENANT_ENDPOINT).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + OTHER_ACCESS_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath(TENANT_ID_PATH).value(OTHER_TENANT_ID.toString()));
        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenOuterTenantBound_thenRestoreItAfterRequest() throws Exception {
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(createVerifiedAccessToken());

        TenantContext.callWithTenant(OTHER_TENANT_ID, () -> {
            mockMvc.perform(get(TENANT_ENDPOINT).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(TENANT_ID_PATH).value(TEST_TENANT_ID.toString()));
            assertEquals(OTHER_TENANT_ID, TenantContext.currentTenantId());
            return null;
        });

        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenAuthorizationMissing_thenRejectBeforeTenantBinding() throws Exception {
        mockMvc.perform(get(TENANT_ENDPOINT))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath(ERROR_CODE_PATH).value("INVALID_ACCESS_TOKEN"));

        verifyNoInteractions(accessTokenVerifierMock);
        assertFalse(TenantContext.isBound());
    }

    @ParameterizedTest
    @MethodSource("tokensWithoutTenant")
    void testWhenVerifierProvidesNoTenant_thenReturnConfigurationError(VerifiedAccessToken verifiedToken)
            throws Exception {
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(verifiedToken);

        mockMvc.perform(get(TENANT_ENDPOINT).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isInternalServerError())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(ERROR_CODE_PATH).value("INVALID_CONFIGURATION"))
                .andExpect(jsonPath(ERROR_MESSAGE_PATH).value(MISSING_TENANT_MESSAGE))
                .andExpect(jsonPath(ERROR_STATUS_CODE_PATH).value(HttpStatus.INTERNAL_SERVER_ERROR.value()))
                .andExpect(request().attribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, nullValue()));

        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenControllerThrows_thenHandleErrorAndClearTenant() throws Exception {
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(createVerifiedAccessToken());

        mockMvc.perform(get(CONTROLLER_ERROR_ENDPOINT).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(ERROR_CODE_PATH).value("INVALID_REQUEST"))
                .andExpect(jsonPath(ERROR_MESSAGE_PATH).value(ERROR_MESSAGE_TEMPLATE.formatted(TEST_TENANT_ID)))
                .andExpect(request().attribute(VERIFIED_ACCESS_TOKEN_ATTRIBUTE, nullValue()));

        assertFalse(TenantContext.isBound());
    }

    private static Stream<VerifiedAccessToken> tokensWithoutTenant() {
        return Stream.of(null, createVerifiedAccessToken(null));
    }
}
