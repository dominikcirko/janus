package janus.identity.user.adapter.in.web;

import janus.common.TenantContext;
import janus.common.exceptionhandler.GlobalExceptionHandler;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import janus.identity.user.adapter.in.web.dto.InternalRegistrationRequest;
import janus.identity.user.adapter.in.web.dto.InternalRegistrationResponse;
import janus.identity.user.adapter.in.web.mapper.UserWebMapperImpl;
import janus.identity.user.adapter.in.web.security.testhelper.InternalCredentialAuthenticationFilterTestConfig;
import janus.identity.user.application.port.usecase.UserRegistrationUseCase;
import janus.identity.user.application.port.usecase.model.UserCreateInput;
import janus.identity.user.testdata.UserTestDataFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static janus.identity.user.testdata.UserTestDataFactory.TEST_EMAIL;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_PASSWORD;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_USER_ID;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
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

@WebMvcTest(InternalRegistrationController.class)
@Import({InternalCredentialAuthenticationFilterTestConfig.class, UserWebMapperImpl.class,
        GlobalExceptionHandler.class})
@TestPropertySource(properties = {
        "janus.security.credential-verification-service-token=test-service-token",
        "app.debug=false"
})
public class InternalRegistrationControllerTest {

    private static final UUID TEST_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String SERVICE_AUTHORIZATION = "Bearer test-service-token";
    private static final String NO_STORE = "no-store";
    private static final String TENANT_ID_FIELD = "tenantId";
    private static final String EMAIL_FIELD = "email";
    private static final String PASSWORD_FIELD = "password";
    private static final String USER_METADATA_FIELD = "userMetadata";
    private static final String USER_ID_PATH = "$.userId";
    private static final String SUCCESS_PATH = "$.success";
    private static final String ERROR_CODE_PATH = "$.error.errorCode";
    private static final String ERROR_STATUS_CODE_PATH = "$.error.statusCode";
    private static final String ERROR_DETAILS_PATH = "$.error.details";
    private static final String DEBUG_MESSAGE_PATH = "$.error.debugMessage";
    private static final String REQUEST_PATH = "$.path";
    private static final String VALIDATION_ERROR_CODE = "VALIDATION_ERROR";
    private static final String MALFORMED_REQUEST_ERROR_CODE = "MALFORMED_REQUEST";
    private static final String FIELD_ERROR_SEPARATOR = ": ";
    private static final String SPACE = " ";
    private static final String TAB = "\t";
    private static final String NEWLINE = "\n";
    private static final String EM_SPACE = "\u2003";
    private static final String BACKEND_FAILURE_MESSAGE = "Registration storage is unavailable";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private UserRegistrationUseCase registrationUseCaseMock;

    private UserCreateInput validInput;
    private InternalRegistrationRequest validRequest;

    @BeforeEach
    void setUp() {
        validInput = UserTestDataFactory.createValidInput();
        validRequest = new InternalRegistrationRequest(TEST_TENANT_ID, validInput.email(), validInput.password(),
                validInput.displayName(), validInput.givenName(), validInput.familyName(), validInput.pictureUri(),
                validInput.userMetadata());
    }

    @AfterEach
    void tearDown() {
        assertFalse(TenantContext.isBound());
    }

    @ParameterizedTest
    @MethodSource("tenantIds")
    void testWhenRegistrationValid_thenMapProfileAndBindRequestedTenant(UUID tenantId) throws Exception {
        var request = new InternalRegistrationRequest(tenantId, validInput.email(), validInput.password(),
                validInput.displayName(), validInput.givenName(), validInput.familyName(), validInput.pictureUri(),
                validInput.userMetadata());
        var output = UserTestDataFactory.createActiveOutput(TEST_USER_ID);
        when(registrationUseCaseMock.registerUser(validInput)).thenAnswer(_ -> {
            assertEquals(tenantId, TenantContext.currentTenantId());
            return output;
        });

        mockMvc.perform(post(InternalRegistrationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(content().json(objectMapper.writeValueAsString(new InternalRegistrationResponse(TEST_USER_ID)),
                        JsonCompareMode.STRICT));

        verify(registrationUseCaseMock).registerUser(validInput);
    }

    @Test
    void testWhenOptionalProfileFieldsAbsentAndMetadataEmpty_thenRegisterUser() throws Exception {
        var input = new UserCreateInput(TEST_EMAIL, TEST_PASSWORD, null, null, null, null, Map.of());
        var body = objectMapper.createObjectNode().put(TENANT_ID_FIELD, TEST_TENANT_ID.toString())
                .put(EMAIL_FIELD, TEST_EMAIL).put(PASSWORD_FIELD, TEST_PASSWORD);
        body.set(USER_METADATA_FIELD, objectMapper.createObjectNode());
        when(registrationUseCaseMock.registerUser(input)).thenReturn(UserTestDataFactory.createActiveOutput(TEST_USER_ID));

        mockMvc.perform(post(InternalRegistrationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath(USER_ID_PATH).value(TEST_USER_ID.toString()));

        verify(registrationUseCaseMock).registerUser(input);
    }

    @Test
    void testWhenPasswordHasWhitespaceAndMetadataNested_thenPassValuesUnchanged() throws Exception {
        var password = SPACE + TEST_PASSWORD + SPACE;
        Map<String, Object> metadata = Map.of("preferences", Map.of("newsletter", true),
                "groups", List.of("engineering", "security"));
        var input = new UserCreateInput(TEST_EMAIL, password, validInput.displayName(), validInput.givenName(),
                validInput.familyName(), validInput.pictureUri(), metadata);
        var request = new InternalRegistrationRequest(TEST_TENANT_ID, input.email(), input.password(),
                input.displayName(), input.givenName(), input.familyName(), input.pictureUri(), input.userMetadata());
        when(registrationUseCaseMock.registerUser(input)).thenReturn(UserTestDataFactory.createActiveOutput(TEST_USER_ID));

        mockMvc.perform(post(InternalRegistrationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());

        verify(registrationUseCaseMock).registerUser(input);
    }

    @Test
    void testWhenOuterTenantBound_thenRestoreItAfterRegistration() throws Exception {
        when(registrationUseCaseMock.registerUser(validInput)).thenAnswer(_ -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            return UserTestDataFactory.createActiveOutput(TEST_USER_ID);
        });

        TenantContext.callWithTenant(OTHER_TENANT_ID, () -> {
            mockMvc.perform(post(InternalRegistrationController.PATH)
                            .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                            .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(validRequest)))
                    .andExpect(status().isCreated());

            assertEquals(OTHER_TENANT_ID, TenantContext.currentTenantId());
            return null;
        });

        verify(registrationUseCaseMock).registerUser(validInput);
    }

    @Test
    void testWhenEmailAlreadyRegistered_thenReturnConflictAndRestoreOuterTenant() throws Exception {
        var failure = new ResourceAlreadyExistsException("User", EMAIL_FIELD, TEST_EMAIL);
        when(registrationUseCaseMock.registerUser(validInput)).thenAnswer(_ -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            throw failure;
        });

        TenantContext.callWithTenant(OTHER_TENANT_ID, () -> {
            var result = mockMvc.perform(post(InternalRegistrationController.PATH)
                            .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                            .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(validRequest)))
                    .andExpect(status().isConflict())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                    .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                    .andExpect(jsonPath(ERROR_CODE_PATH).value("RESOURCE_ALREADY_EXISTS"))
                    .andExpect(jsonPath(ERROR_STATUS_CODE_PATH).value(HttpStatus.CONFLICT.value()))
                    .andExpect(jsonPath(REQUEST_PATH).value(InternalRegistrationController.PATH))
                    .andReturn();

            assertSame(failure, result.getResolvedException());
            assertEquals(OTHER_TENANT_ID, TenantContext.currentTenantId());
            return null;
        });
    }

    @Test
    void testWhenRegistrationServiceFails_thenRestoreOuterTenantAndReturnSanitizedServerError() throws Exception {
        var failure = new DataAccessResourceFailureException(BACKEND_FAILURE_MESSAGE);
        when(registrationUseCaseMock.registerUser(validInput)).thenAnswer(_ -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            throw failure;
        });

        TenantContext.callWithTenant(OTHER_TENANT_ID, () -> {
            var result = mockMvc.perform(post(InternalRegistrationController.PATH)
                            .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                            .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(validRequest)))
                    .andExpect(status().isInternalServerError())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                    .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                    .andExpect(jsonPath(ERROR_CODE_PATH).value(HttpStatus.INTERNAL_SERVER_ERROR.name()))
                    .andExpect(jsonPath(DEBUG_MESSAGE_PATH).doesNotExist())
                    .andExpect(content().string(not(containsString(BACKEND_FAILURE_MESSAGE))))
                    .andExpect(content().string(not(containsString(TEST_PASSWORD))))
                    .andReturn();

            assertSame(failure, result.getResolvedException());
            assertEquals(OTHER_TENANT_ID, TenantContext.currentTenantId());
            return null;
        });
    }

    @ParameterizedTest
    @MethodSource("invalidRequiredValues")
    void testWhenRequiredValueMissingOrBlank_thenReturnFieldErrorBeforeRegistration(String field, String value)
            throws Exception {
        var body = (ObjectNode) objectMapper.valueToTree(validRequest);
        body.put(field, value);

        mockMvc.perform(post(InternalRegistrationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(SUCCESS_PATH).value(false))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(VALIDATION_ERROR_CODE))
                .andExpect(jsonPath(ERROR_DETAILS_PATH, hasItem(startsWith(field + FIELD_ERROR_SEPARATOR))));

        verifyNoInteractions(registrationUseCaseMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {TENANT_ID_FIELD, EMAIL_FIELD, PASSWORD_FIELD, USER_METADATA_FIELD})
    void testWhenRequiredJsonPropertyAbsent_thenReturnFieldErrorBeforeRegistration(String field) throws Exception {
        var body = (ObjectNode) objectMapper.valueToTree(validRequest);
        body.remove(field);

        mockMvc.perform(post(InternalRegistrationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(VALIDATION_ERROR_CODE))
                .andExpect(jsonPath(ERROR_DETAILS_PATH, hasItem(startsWith(field + FIELD_ERROR_SEPARATOR))));

        verifyNoInteractions(registrationUseCaseMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-an-email", "user@", "@example.com"})
    void testWhenEmailFormatInvalid_thenRejectBeforeRegistration(String email) throws Exception {
        var body = (ObjectNode) objectMapper.valueToTree(validRequest);
        body.put(EMAIL_FIELD, email);

        mockMvc.perform(post(InternalRegistrationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(VALIDATION_ERROR_CODE))
                .andExpect(jsonPath(ERROR_DETAILS_PATH, hasItem(startsWith(EMAIL_FIELD + FIELD_ERROR_SEPARATOR))));

        verifyNoInteractions(registrationUseCaseMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-uuid", ""})
    void testWhenTenantIdInvalid_thenRejectBeforeRegistration(String tenantId) throws Exception {
        var body = (ObjectNode) objectMapper.valueToTree(validRequest);
        body.put(TENANT_ID_FIELD, tenantId);

        mockMvc.perform(post(InternalRegistrationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(registrationUseCaseMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "\"profile\"", "", "{"})
    void testWhenBodyMalformedOrNotRequestObject_thenRejectBeforeRegistration(String body) throws Exception {
        mockMvc.perform(post(InternalRegistrationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(MALFORMED_REQUEST_ERROR_CODE));

        verifyNoInteractions(registrationUseCaseMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"[\"engineering\"]", "\"metadata\"", "true"})
    void testWhenMetadataNotObject_thenRejectBeforeRegistration(String metadata) throws Exception {
        var body = (ObjectNode) objectMapper.valueToTree(validRequest);
        body.set(USER_METADATA_FIELD, objectMapper.readTree(metadata));

        mockMvc.perform(post(InternalRegistrationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(MALFORMED_REQUEST_ERROR_CODE));

        verifyNoInteractions(registrationUseCaseMock);
    }

    @Test
    void testWhenRequestMethodUnsupported_thenRejectBeforeRegistration() throws Exception {
        mockMvc.perform(get(InternalRegistrationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW, HttpMethod.POST.name()));

        verifyNoInteractions(registrationUseCaseMock);
    }

    @Test
    void testWhenContentTypeUnsupported_thenRejectBeforeRegistration() throws Exception {
        mockMvc.perform(post(InternalRegistrationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.TEXT_PLAIN).content(objectMapper.writeValueAsString(validRequest)))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(header().string(HttpHeaders.ACCEPT, containsString(MediaType.APPLICATION_JSON_VALUE)));

        verifyNoInteractions(registrationUseCaseMock);
    }

    private static Stream<UUID> tenantIds() {
        return Stream.of(TEST_TENANT_ID, OTHER_TENANT_ID);
    }

    private static Stream<Arguments> invalidRequiredValues() {
        var blankCredentials = Stream.of(null, "", SPACE, TAB, NEWLINE, EM_SPACE)
                .flatMap(value -> Stream.of(Arguments.of(EMAIL_FIELD, value), Arguments.of(PASSWORD_FIELD, value)));
        return Stream.concat(blankCredentials, Stream.of(
                Arguments.of(TENANT_ID_FIELD, null), Arguments.of(USER_METADATA_FIELD, null)));
    }
}
