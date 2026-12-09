package janus.tenancy.tenant.adapter.in.web;

import janus.common.exceptionhandler.GlobalExceptionHandler;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.tenancy.tenant.adapter.in.web.security.InternalServiceAuthenticator;
import janus.tenancy.tenant.application.port.usecase.TenantUseCase;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;
import java.util.stream.Stream;

import static janus.tenancy.tenant.testdata.TenantTestDataFactory.TEST_TENANT_ID;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(InternalTenantIssuerController.class)
@Import({InternalServiceAuthenticator.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "janus.security.tenant-issuer-service-token=tenant-service-test-token",
        "app.debug=false"
})
public class InternalTenantIssuerControllerTest {

    private static final UUID OTHER_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String ISSUER_ENDPOINT = InternalTenantIssuerController.PATH + "/{tenantId}/issuer";
    private static final String AUTHORIZATION = "Bearer tenant-service-test-token";
    private static final String ISSUER = "https://issuer.example.test/tenants/production";
    private static final String STORAGE_FAILURE_MESSAGE = "Issuer storage is unavailable";
    private static final String ERROR_CODE_PATH = "$.error.errorCode";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TenantUseCase tenantUseCaseMock;

    @ParameterizedTest
    @MethodSource("tenantIds")
    void testWhenServiceCredentialValid_thenReturnIssuerForRequestedTenant(UUID tenantId) throws Exception {
        when(tenantUseCaseMock.getIssuer(tenantId)).thenReturn(ISSUER);

        mockMvc.perform(get(ISSUER_ENDPOINT, tenantId).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("{\"issuer\":\"%s\"}".formatted(ISSUER), JsonCompareMode.STRICT));

        verify(tenantUseCaseMock).getIssuer(tenantId);
    }

    @ParameterizedTest
    @MethodSource("rejectedAuthorizations")
    void testWhenServiceCredentialMissingOrInvalid_thenChallengeBeforeIssuerLookup(String authorization)
            throws Exception {
        var request = get(ISSUER_ENDPOINT, TEST_TENANT_ID);
        if (authorization != null) {
            request.header(HttpHeaders.AUTHORIZATION, authorization);
        }

        mockMvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().string(""));

        verifyNoInteractions(tenantUseCaseMock);
    }

    @ParameterizedTest
    @MethodSource("lookupFailures")
    void testWhenIssuerLookupFails_thenUseSharedErrorResponse(
            RuntimeException failure, HttpStatus expectedStatus, String errorCode) throws Exception {
        when(tenantUseCaseMock.getIssuer(TEST_TENANT_ID)).thenThrow(failure);

        var result = mockMvc.perform(get(ISSUER_ENDPOINT, TEST_TENANT_ID)
                        .header(HttpHeaders.AUTHORIZATION, AUTHORIZATION))
                .andExpect(status().is(expectedStatus.value()))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(errorCode))
                .andExpect(jsonPath("$.error.statusCode").value(expectedStatus.value()))
                .andExpect(jsonPath("$.path").value(InternalTenantIssuerController.PATH + "/" + TEST_TENANT_ID + "/issuer"))
                .andExpect(jsonPath("$.error.debugMessage").doesNotExist())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(content().string(not(containsString(STORAGE_FAILURE_MESSAGE))))
                .andReturn();

        assertSame(failure, result.getResolvedException());
    }

    @Test
    void testWhenTenantIdMalformed_thenRejectUuidBindingBeforeIssuerLookup() throws Exception {
        mockMvc.perform(get(ISSUER_ENDPOINT, "not-a-uuid").header(HttpHeaders.AUTHORIZATION, AUTHORIZATION))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_CODE_PATH).value("TYPE_MISMATCH"));

        verifyNoInteractions(tenantUseCaseMock);
    }

    @Test
    void testWhenMethodUnsupported_thenRejectBeforeIssuerLookup() throws Exception {
        mockMvc.perform(post(ISSUER_ENDPOINT, TEST_TENANT_ID).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION))
                .andExpect(status().isMethodNotAllowed());

        verifyNoInteractions(tenantUseCaseMock);
    }

    private static Stream<UUID> tenantIds() {
        return Stream.of(TEST_TENANT_ID, OTHER_TENANT_ID);
    }

    private static Stream<String> rejectedAuthorizations() {
        return Stream.of(null, "", "Basic tenant-service-test-token", "Bearer wrong-token");
    }

    private static Stream<Arguments> lookupFailures() {
        return Stream.of(
                Arguments.of(new ResourceNotFoundException("Tenant", "id", TEST_TENANT_ID),
                        HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND"),
                Arguments.of(new InvalidRequestException("Tenant id is invalid"),
                        HttpStatus.BAD_REQUEST, "INVALID_REQUEST"),
                Arguments.of(new InvalidServiceResponseException("Issuer service response is invalid"),
                        HttpStatus.BAD_GATEWAY, "INVALID_SERVICE_RESPONSE"),
                Arguments.of(new DataAccessResourceFailureException(STORAGE_FAILURE_MESSAGE),
                        HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR"));
    }
}
