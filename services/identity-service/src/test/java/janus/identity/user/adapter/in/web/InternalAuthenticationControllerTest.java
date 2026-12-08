package janus.identity.user.adapter.in.web;

import janus.common.TenantContext;
import janus.common.exceptionhandler.GlobalExceptionHandler;
import janus.identity.user.adapter.in.web.dto.InternalAuthenticationRequest;
import janus.identity.user.adapter.in.web.security.testhelper.InternalCredentialAuthenticationFilterTestConfig;
import janus.identity.user.application.port.usecase.PasswordCredentialUseCase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import static janus.identity.user.testdata.UserTestDataFactory.TEST_EMAIL;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_PASSWORD;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_USER_ID;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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

@WebMvcTest(InternalAuthenticationController.class)
@Import({InternalCredentialAuthenticationFilterTestConfig.class,
        InternalAuthenticationExceptionHandler.class, GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "janus.security.credential-verification-service-token=test-service-token",
        "app.debug=false"
})
public class InternalAuthenticationControllerTest {

    private static final UUID TEST_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String SERVICE_AUTHORIZATION = "Bearer test-service-token";
    private static final String NO_STORE = "no-store";
    private static final String TENANT_ID_FIELD = "tenantId";
    private static final String EMAIL_FIELD = "email";
    private static final String PASSWORD_FIELD = "password";
    private static final String USER_ID_PATH = "$.userId";
    private static final String SPACE = " ";
    private static final String TAB = "\t";
    private static final String NEWLINE = "\n";
    private static final String EM_SPACE = "\u2003";
    private static final String BACKEND_FAILURE_MESSAGE = "Credential storage is unavailable";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private PasswordCredentialUseCase passwordCredentialUseCaseMock;

    @AfterEach
    void tearDown() {
        assertFalse(TenantContext.isBound());
    }

    @ParameterizedTest
    @MethodSource("tenantIds")
    void testWhenTenantRequested_thenBindThatTenantAndReturnAuthenticatedUser(UUID tenantId) throws Exception {
        var request = new InternalAuthenticationRequest(tenantId, TEST_EMAIL, TEST_PASSWORD);
        when(passwordCredentialUseCaseMock.authenticate(TEST_EMAIL, TEST_PASSWORD)).thenAnswer(_ -> {
            assertEquals(tenantId, TenantContext.currentTenantId());
            return Optional.of(TEST_USER_ID);
        });

        mockMvc.perform(post(InternalAuthenticationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(USER_ID_PATH).value(TEST_USER_ID.toString()));

        verify(passwordCredentialUseCaseMock).authenticate(TEST_EMAIL, TEST_PASSWORD);
    }

    @Test
    void testWhenCredentialsHaveSurroundingWhitespace_thenPassThemUnchanged() throws Exception {
        var email = SPACE + TEST_EMAIL.toUpperCase(Locale.ROOT) + SPACE;
        var password = SPACE + TEST_PASSWORD + SPACE;
        var request = new InternalAuthenticationRequest(TEST_TENANT_ID, email, password);
        when(passwordCredentialUseCaseMock.authenticate(email, password)).thenReturn(Optional.of(TEST_USER_ID));

        mockMvc.perform(post(InternalAuthenticationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(USER_ID_PATH).value(TEST_USER_ID.toString()));

        verify(passwordCredentialUseCaseMock).authenticate(email, password);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void testWhenOuterTenantBound_thenUseRequestTenantAndRestoreOuterAfterAuthentication(boolean accepted)
            throws Exception {
        var request = new InternalAuthenticationRequest(TEST_TENANT_ID, TEST_EMAIL, TEST_PASSWORD);
        when(passwordCredentialUseCaseMock.authenticate(TEST_EMAIL, TEST_PASSWORD)).thenAnswer(_ -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            return accepted ? Optional.of(TEST_USER_ID) : Optional.empty();
        });

        TenantContext.callWithTenant(OTHER_TENANT_ID, () -> {
            var expectedStatus = accepted ? HttpStatus.OK : HttpStatus.FORBIDDEN;
            mockMvc.perform(post(InternalAuthenticationController.PATH)
                            .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                            .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().is(expectedStatus.value()));

            assertEquals(OTHER_TENANT_ID, TenantContext.currentTenantId());
            return null;
        });
    }

    @Test
    void testWhenAuthenticationServiceFails_thenRestoreOuterTenantAndReturnServerErrorWithoutDebugDetails()
            throws Exception {
        var request = new InternalAuthenticationRequest(TEST_TENANT_ID, TEST_EMAIL, TEST_PASSWORD);
        var failure = new DataAccessResourceFailureException(BACKEND_FAILURE_MESSAGE);
        when(passwordCredentialUseCaseMock.authenticate(TEST_EMAIL, TEST_PASSWORD)).thenAnswer(_ -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            throw failure;
        });

        TenantContext.callWithTenant(OTHER_TENANT_ID, () -> {
            var result = mockMvc.perform(post(InternalAuthenticationController.PATH)
                            .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                            .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                    .andExpect(status().isInternalServerError())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                    .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                    .andExpect(jsonPath("$.error.errorCode").value("INTERNAL_SERVER_ERROR"))
                    .andExpect(jsonPath("$.error.debugMessage").doesNotExist())
                    .andExpect(content().string(not(containsString(BACKEND_FAILURE_MESSAGE))))
                    .andReturn();

            assertSame(failure, result.getResolvedException());
            assertEquals(OTHER_TENANT_ID, TenantContext.currentTenantId());
            return null;
        });
    }

    @ParameterizedTest
    @MethodSource("invalidRequests")
    void testWhenRequiredValueMissingOrBlank_thenReturnEmptyBadRequestBeforeAuthentication(
            InternalAuthenticationRequest request) throws Exception {
        mockMvc.perform(post(InternalAuthenticationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(content().string(""));

        verifyNoInteractions(passwordCredentialUseCaseMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {TENANT_ID_FIELD, EMAIL_FIELD, PASSWORD_FIELD})
    void testWhenRequiredJsonPropertyAbsent_thenReturnEmptyBadRequestBeforeAuthentication(String property)
            throws Exception {
        var request = new InternalAuthenticationRequest(TEST_TENANT_ID, TEST_EMAIL, TEST_PASSWORD);
        var body = (ObjectNode) objectMapper.valueToTree(request);
        body.remove(property);

        mockMvc.perform(post(InternalAuthenticationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(""));

        verifyNoInteractions(passwordCredentialUseCaseMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-uuid", ""})
    void testWhenTenantIdInvalid_thenReturnEmptyBadRequestBeforeAuthentication(String tenantId) throws Exception {
        var body = objectMapper.createObjectNode().put(TENANT_ID_FIELD, tenantId)
                .put(EMAIL_FIELD, TEST_EMAIL).put(PASSWORD_FIELD, TEST_PASSWORD);

        mockMvc.perform(post(InternalAuthenticationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(""));

        verifyNoInteractions(passwordCredentialUseCaseMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "\"credentials\"", ""})
    void testWhenBodyNotRequestObject_thenReturnEmptyBadRequestBeforeAuthentication(String body) throws Exception {
        mockMvc.perform(post(InternalAuthenticationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(""));

        verifyNoInteractions(passwordCredentialUseCaseMock);
    }

    @Test
    void testWhenContentTypeUnsupported_thenReturnUnsupportedMediaTypeBeforeAuthentication() throws Exception {
        var request = new InternalAuthenticationRequest(TEST_TENANT_ID, TEST_EMAIL, TEST_PASSWORD);

        mockMvc.perform(post(InternalAuthenticationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.TEXT_PLAIN).content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnsupportedMediaType());

        verifyNoInteractions(passwordCredentialUseCaseMock);
    }

    @Test
    void testWhenRequestMethodUnsupported_thenReturnMethodNotAllowedBeforeAuthentication() throws Exception {
        mockMvc.perform(get(InternalAuthenticationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION))
                .andExpect(status().isMethodNotAllowed());

        verifyNoInteractions(passwordCredentialUseCaseMock);
    }

    private static Stream<UUID> tenantIds() {
        return Stream.of(TEST_TENANT_ID, OTHER_TENANT_ID);
    }

    private static Stream<InternalAuthenticationRequest> invalidRequests() {
        return Stream.of(
                new InternalAuthenticationRequest(null, TEST_EMAIL, TEST_PASSWORD),
                new InternalAuthenticationRequest(TEST_TENANT_ID, null, TEST_PASSWORD),
                new InternalAuthenticationRequest(TEST_TENANT_ID, "", TEST_PASSWORD),
                new InternalAuthenticationRequest(TEST_TENANT_ID, SPACE, TEST_PASSWORD),
                new InternalAuthenticationRequest(TEST_TENANT_ID, TAB, TEST_PASSWORD),
                new InternalAuthenticationRequest(TEST_TENANT_ID, NEWLINE, TEST_PASSWORD),
                new InternalAuthenticationRequest(TEST_TENANT_ID, EM_SPACE, TEST_PASSWORD),
                new InternalAuthenticationRequest(TEST_TENANT_ID, TEST_EMAIL, null),
                new InternalAuthenticationRequest(TEST_TENANT_ID, TEST_EMAIL, ""),
                new InternalAuthenticationRequest(TEST_TENANT_ID, TEST_EMAIL, SPACE),
                new InternalAuthenticationRequest(TEST_TENANT_ID, TEST_EMAIL, TAB),
                new InternalAuthenticationRequest(TEST_TENANT_ID, TEST_EMAIL, NEWLINE),
                new InternalAuthenticationRequest(TEST_TENANT_ID, TEST_EMAIL, EM_SPACE));
    }
}
