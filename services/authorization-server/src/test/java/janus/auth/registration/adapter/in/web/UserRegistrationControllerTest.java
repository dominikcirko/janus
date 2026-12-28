package janus.auth.registration.adapter.in.web;

import janus.auth.registration.adapter.in.web.dto.UserRegistrationResponse;
import janus.auth.registration.adapter.in.web.mapper.UserRegistrationWebMapperImpl;
import janus.auth.registration.application.port.usecase.UserRegistrationUseCase;
import janus.common.config.web.ExceptionHandlingConfig;
import janus.common.config.web.ApiVersioningConfig;
import janus.common.exceptionhandler.JanusBaseException;
import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.stream.Stream;

import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.TEST_CLIENT_ID;
import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.TEST_EMAIL;
import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.TEST_USER_ID;
import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.createInputWithoutProfile;
import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.createValidInput;
import static janus.auth.registration.testdata.UserRegistrationTestDataFactory.createValidRequest;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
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

@WebMvcTest(UserRegistrationController.class)
@Import({UserRegistrationWebMapperImpl.class, ExceptionHandlingConfig.class, ApiVersioningConfig.class})
public class UserRegistrationControllerTest {

    private static final String REGISTRATION_PATH = UserRegistrationController.PATH.replace("{version}", "v1");
    private static final String CLIENT_ID_FIELD = "clientId";
    private static final String EMAIL_FIELD = "email";
    private static final String PASSWORD_FIELD = "password";
    private static final String METADATA_FIELD = "userMetadata";
    private static final String ERROR_CODE_PATH = "$.error.errorCode";
    private static final String ERROR_STATUS_PATH = "$.error.statusCode";
    private static final String ERROR_DETAILS_PATH = "$.error.details";
    private static final String REQUEST_PATH = "$.path";
    private static final String VALIDATION_ERROR_CODE = "VALIDATION_ERROR";
    private static final String MALFORMED_ERROR_CODE = "MALFORMED_REQUEST";
    private static final String SPACE = " ";
    private static final String FIELD_ERROR_SEPARATOR = ": ";
    private static final String NO_STORE = "no-store";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private UserRegistrationUseCase registrationUseCaseMock;

    @Test
    void testWhenRegistrationValid_thenMapProfileAndMetadataAndReturnOnlyCreatedUserId() throws Exception {
        var input = createValidInput();
        when(registrationUseCaseMock.register(TEST_CLIENT_ID, input)).thenReturn(TEST_USER_ID);

        mockMvc.perform(post(REGISTRATION_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createValidRequest())))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(content().json(objectMapper.writeValueAsString(new UserRegistrationResponse(TEST_USER_ID)),
                        JsonCompareMode.STRICT));

        verify(registrationUseCaseMock).register(TEST_CLIENT_ID, input);
    }

    @Test
    void testWhenOptionalProfileOmittedAndMetadataEmpty_thenMapNullProfileFields() throws Exception {
        var body = (ObjectNode) objectMapper.valueToTree(createValidRequest());
        body.remove(List.of("displayName", "givenName", "familyName", "pictureUri"));
        body.set(METADATA_FIELD, objectMapper.createObjectNode());
        var input = createInputWithoutProfile();
        when(registrationUseCaseMock.register(TEST_CLIENT_ID, input)).thenReturn(TEST_USER_ID);

        mockMvc.perform(post(REGISTRATION_PATH)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(content().json(objectMapper.writeValueAsString(new UserRegistrationResponse(TEST_USER_ID)),
                        JsonCompareMode.STRICT));

        verify(registrationUseCaseMock).register(TEST_CLIENT_ID, input);
    }

    @ParameterizedTest
    @MethodSource("invalidRequiredValues")
    void testWhenRequiredValueMissingOrBlank_thenReturnFieldErrorBeforeRegistration(String field, String value)
            throws Exception {
        var body = (ObjectNode) objectMapper.valueToTree(createValidRequest());
        body.put(field, value);

        mockMvc.perform(post(REGISTRATION_PATH)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(VALIDATION_ERROR_CODE))
                .andExpect(jsonPath(ERROR_DETAILS_PATH, hasItem(startsWith(field + FIELD_ERROR_SEPARATOR))));

        verifyNoInteractions(registrationUseCaseMock);
    }

    private static Stream<Arguments> invalidRequiredValues() {
        return Stream.concat(
                Stream.of(null, "", SPACE).flatMap(value -> Stream.of(
                        Arguments.of(CLIENT_ID_FIELD, value), Arguments.of(EMAIL_FIELD, value),
                        Arguments.of(PASSWORD_FIELD, value))),
                Stream.of(Arguments.of(METADATA_FIELD, null)));
    }

    @ParameterizedTest
    @ValueSource(strings = {CLIENT_ID_FIELD, EMAIL_FIELD, PASSWORD_FIELD, METADATA_FIELD})
    void testWhenRequiredJsonPropertyAbsent_thenReturnFieldErrorBeforeRegistration(String field) throws Exception {
        var body = (ObjectNode) objectMapper.valueToTree(createValidRequest());
        body.remove(field);

        mockMvc.perform(post(REGISTRATION_PATH)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(VALIDATION_ERROR_CODE))
                .andExpect(jsonPath(ERROR_DETAILS_PATH, hasItem(startsWith(field + FIELD_ERROR_SEPARATOR))));

        verifyNoInteractions(registrationUseCaseMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-an-email", "user@"})
    void testWhenEmailFormatInvalid_thenRejectBeforeRegistration(String email) throws Exception {
        var body = (ObjectNode) objectMapper.valueToTree(createValidRequest());
        body.put(EMAIL_FIELD, email);

        mockMvc.perform(post(REGISTRATION_PATH)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(VALIDATION_ERROR_CODE))
                .andExpect(jsonPath(ERROR_DETAILS_PATH, hasItem(startsWith(EMAIL_FIELD + FIELD_ERROR_SEPARATOR))));

        verifyNoInteractions(registrationUseCaseMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "", "null"})
    void testWhenBodyMalformedOrMissing_thenRejectBeforeRegistration(String body) throws Exception {
        mockMvc.perform(post(REGISTRATION_PATH)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(MALFORMED_ERROR_CODE));

        verifyNoInteractions(registrationUseCaseMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "true"})
    void testWhenMetadataNotObject_thenRejectBeforeRegistration(String metadata) throws Exception {
        var body = (ObjectNode) objectMapper.valueToTree(createValidRequest());
        body.set(METADATA_FIELD, objectMapper.readTree(metadata));

        mockMvc.perform(post(REGISTRATION_PATH)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(MALFORMED_ERROR_CODE));

        verifyNoInteractions(registrationUseCaseMock);
    }

    @ParameterizedTest
    @MethodSource("registrationFailures")
    void testWhenRegistrationRejected_thenReturnGeneralApiError(
            JanusBaseException failure, HttpStatus expectedStatus, String expectedCode) throws Exception {
        var input = createValidInput();
        when(registrationUseCaseMock.register(TEST_CLIENT_ID, input)).thenThrow(failure);

        var result = mockMvc.perform(post(REGISTRATION_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createValidRequest())))
                .andExpect(status().is(expectedStatus.value()))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(expectedCode))
                .andExpect(jsonPath(ERROR_STATUS_PATH).value(expectedStatus.value()))
                .andExpect(jsonPath(REQUEST_PATH).value(REGISTRATION_PATH))
                .andReturn();

        assertSame(failure, result.getResolvedException());
    }

    private static Stream<Arguments> registrationFailures() {
        return Stream.of(
                Arguments.of(new InvalidRequestException("Unknown client"), HttpStatus.BAD_REQUEST, "INVALID_REQUEST"),
                Arguments.of(new ForbiddenException("Client disabled"), HttpStatus.FORBIDDEN, "FORBIDDEN"),
                Arguments.of(new ResourceAlreadyExistsException("User", EMAIL_FIELD, TEST_EMAIL),
                        HttpStatus.CONFLICT, "RESOURCE_ALREADY_EXISTS"),
                Arguments.of(new InvalidServiceResponseException("Identity unavailable"),
                        HttpStatus.BAD_GATEWAY, "INVALID_SERVICE_RESPONSE"));
    }

    @Test
    void testWhenMethodUnsupported_thenRejectBeforeRegistration() throws Exception {
        mockMvc.perform(get(REGISTRATION_PATH))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW, HttpMethod.POST.name()));

        verifyNoInteractions(registrationUseCaseMock);
    }

    @Test
    void testWhenContentTypeUnsupported_thenRejectBeforeRegistration() throws Exception {
        mockMvc.perform(post(REGISTRATION_PATH).contentType(MediaType.TEXT_PLAIN)
                        .content(objectMapper.writeValueAsString(createValidRequest())))
                .andExpect(status().isUnsupportedMediaType());

        verifyNoInteractions(registrationUseCaseMock);
    }
}
