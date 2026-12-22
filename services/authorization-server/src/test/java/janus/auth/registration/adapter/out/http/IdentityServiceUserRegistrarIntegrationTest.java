package janus.auth.registration.adapter.out.http;

import janus.auth.registration.application.port.usecase.model.UserRegistrationInput;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;

import java.net.SocketTimeoutException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.OTHER_TENANT_ID;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.OTHER_USER_ID;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.TEST_AUTHORIZATION;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.TEST_BASE_URL;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.TEST_EMAIL;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.TEST_PASSWORD;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.TEST_TENANT_ID;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.TEST_USER_ID;
import static janus.auth.testdata.IdentityServiceHttpTestClientFactory.createConfiguredIdentityServiceClient;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

public class IdentityServiceUserRegistrarIntegrationTest {

    private static final String REGISTRATION_ENDPOINT = TEST_BASE_URL + "/internal/identity/register";
    private static final String DISPLAY_NAME = "Test Display Name";
    private static final String GIVEN_NAME = "Test Given Name";
    private static final String FAMILY_NAME = "Test Family Name";
    private static final String PICTURE_URI = "https://pictures.example.com/user.png";
    private static final String PREFERENCES_KEY = "preferences";
    private static final String LANGUAGES_KEY = "languages";
    private static final String EMAIL_NOTIFICATIONS_KEY = "emailNotifications";
    private static final String PRIMARY_LANGUAGE = "en";
    private static final String SECONDARY_LANGUAGE = "hr";
    private static final Map<String, Object> NESTED_METADATA = Map.of(PREFERENCES_KEY, Map.of(
            LANGUAGES_KEY, List.of(PRIMARY_LANGUAGE, SECONDARY_LANGUAGE), EMAIL_NOTIFICATIONS_KEY, true));
    private static final String PROFILE_REQUEST_TEMPLATE = """
            {"tenantId":"%s","email":"%s","password":"%s",
             "displayName":"%s","givenName":"%s","familyName":"%s","pictureUri":"%s",
             "userMetadata":{"preferences":{"languages":["en","hr"],"emailNotifications":true}}}
            """;
    private static final String MINIMAL_REQUEST_TEMPLATE = """
            {"tenantId":"%s","email":"%s","password":"%s",
             "displayName":null,"givenName":null,"familyName":null,"pictureUri":null,"userMetadata":{}}
            """;
    private static final String USER_RESPONSE_TEMPLATE = "{\"userId\":\"%s\"}";
    private static final String REGISTERED_USER_RESPONSE = USER_RESPONSE_TEMPLATE.formatted(TEST_USER_ID);
    private static final String OTHER_USER_RESPONSE = USER_RESPONSE_TEMPLATE.formatted(OTHER_USER_ID);
    private static final String MISSING_USER_MESSAGE = "Identity service did not return a registered user ID";
    private static final String REGISTRATION_FAILURE_MESSAGE = "Identity service could not register the user";
    private static final String INVALID_DETAILS_MESSAGE = "Invalid user registration details";
    private static final String CONFLICT_MESSAGE = "User already exists with email: '%s'".formatted(TEST_EMAIL);
    private static final String SERVICE_ERROR_CODE = "INVALID_SERVICE_RESPONSE";
    private static final String UPSTREAM_DETAILS =
            "upstream registration detail: " + TEST_PASSWORD + " " + TEST_AUTHORIZATION;

    private MockRestServiceServer server;
    private IdentityServiceUserRegistrar userRegistrar;

    @BeforeEach
    void setUp() {
        var builder = createConfiguredIdentityServiceClient().mutate();
        server = MockRestServiceServer.bindTo(builder).build();
        userRegistrar = new IdentityServiceUserRegistrar(builder.build());
    }

    @AfterEach
    void tearDown() {
        server.verify();
    }

    @Test
    void testWhenUserRegistered_thenPostProfileAndNestedMetadataAndReadUserId() {
        expectProfileRegistration(TEST_TENANT_ID)
                .andRespond(withStatus(HttpStatus.CREATED).body(REGISTERED_USER_RESPONSE)
                        .contentType(MediaType.APPLICATION_JSON));

        assertEquals(TEST_USER_ID, userRegistrar.register(TEST_TENANT_ID, createProfileRegistrationInput()));
    }

    @Test
    void testWhenOptionalProfileAbsent_thenSendNullProfileAndEmptyMetadata() {
        expectRegistrationRequest(MINIMAL_REQUEST_TEMPLATE.formatted(TEST_TENANT_ID, TEST_EMAIL, TEST_PASSWORD))
                .andRespond(withStatus(HttpStatus.CREATED).body(REGISTERED_USER_RESPONSE)
                        .contentType(MediaType.APPLICATION_JSON));

        assertEquals(TEST_USER_ID, userRegistrar.register(TEST_TENANT_ID, createMinimalRegistrationInput()));
    }

    @Test
    void testWhenTenantChanges_thenSendSuppliedTenantAndReadNewUserId() {
        expectProfileRegistration(TEST_TENANT_ID)
                .andRespond(withStatus(HttpStatus.CREATED).body(REGISTERED_USER_RESPONSE)
                        .contentType(MediaType.APPLICATION_JSON));
        expectProfileRegistration(OTHER_TENANT_ID)
                .andRespond(withStatus(HttpStatus.CREATED).body(OTHER_USER_RESPONSE)
                        .contentType(MediaType.APPLICATION_JSON));

        assertEquals(TEST_USER_ID, userRegistrar.register(TEST_TENANT_ID, createProfileRegistrationInput()));
        assertEquals(OTHER_USER_ID, userRegistrar.register(OTHER_TENANT_ID, createProfileRegistrationInput()));
    }

    @Test
    void testWhenEmailAlreadyRegistered_thenReportConflictWithoutUpstreamDetails() {
        expectProfileRegistration(TEST_TENANT_ID)
                .andRespond(withStatus(HttpStatus.CONFLICT).body(UPSTREAM_DETAILS).contentType(MediaType.TEXT_PLAIN));

        var input = createProfileRegistrationInput();
        var exception = assertThrows(ResourceAlreadyExistsException.class,
                () -> userRegistrar.register(TEST_TENANT_ID, input));

        assertEquals(CONFLICT_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.CONFLICT, exception.getHttpStatus());
        assertEquals("RESOURCE_ALREADY_EXISTS", exception.getErrorCode());
        assertNull(exception.getCause());
    }

    @Test
    void testWhenDetailsRejected_thenReportBadRequestWithoutUpstreamDetails() {
        expectProfileRegistration(TEST_TENANT_ID)
                .andRespond(withStatus(HttpStatus.BAD_REQUEST).body(UPSTREAM_DETAILS)
                        .contentType(MediaType.TEXT_PLAIN));

        var input = createProfileRegistrationInput();
        var exception = assertThrows(InvalidRequestException.class,
                () -> userRegistrar.register(TEST_TENANT_ID, input));

        assertEquals(INVALID_DETAILS_MESSAGE, exception.getMessage());
        assertEquals(HttpStatus.BAD_REQUEST, exception.getHttpStatus());
        assertEquals("INVALID_REQUEST", exception.getErrorCode());
        assertNull(exception.getCause());
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"OK", "ACCEPTED", "FOUND"})
    void testWhenResponseStatusNotCreated_thenRejectRegisteredUser(HttpStatus status) {
        expectProfileRegistration(TEST_TENANT_ID)
                .andRespond(withStatus(status).body(REGISTERED_USER_RESPONSE).contentType(MediaType.APPLICATION_JSON));

        assertInvalidResponse(MISSING_USER_MESSAGE);
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {"CREATED", "NO_CONTENT"})
    void testWhenResponseEmpty_thenRejectRegisteredUser(HttpStatus status) {
        expectProfileRegistration(TEST_TENANT_ID)
                .andRespond(withStatus(status).contentType(MediaType.APPLICATION_JSON));

        assertInvalidResponse(MISSING_USER_MESSAGE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"userId\":null}", "null"})
    void testWhenUserIdMissingOrNull_thenRejectRegisteredUser(String response) {
        expectProfileRegistration(TEST_TENANT_ID)
                .andRespond(withStatus(HttpStatus.CREATED).body(response)
                        .contentType(MediaType.APPLICATION_JSON));

        assertInvalidResponse(MISSING_USER_MESSAGE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{", "[]", "{\"userId\":\"not-a-uuid\"}", "{\"userId\":{}}"})
    void testWhenResponseMalformedOrUserIdWrongType_thenReportSafeServiceFailure(String response) {
        expectProfileRegistration(TEST_TENANT_ID)
                .andRespond(withStatus(HttpStatus.CREATED).body(response).contentType(MediaType.APPLICATION_JSON));

        assertInvalidResponse(REGISTRATION_FAILURE_MESSAGE);
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus.class, names = {
            "UNAUTHORIZED", "FORBIDDEN", "NOT_FOUND", "TOO_MANY_REQUESTS",
            "INTERNAL_SERVER_ERROR", "SERVICE_UNAVAILABLE"
    })
    void testWhenOtherHttpErrorReturned_thenReportSafeServiceFailure(HttpStatus status) {
        expectProfileRegistration(TEST_TENANT_ID)
                .andRespond(withStatus(status).body(UPSTREAM_DETAILS).contentType(MediaType.TEXT_PLAIN));

        assertInvalidResponse(REGISTRATION_FAILURE_MESSAGE);
    }

    @Test
    void testWhenRequestTimesOut_thenReportSafeServiceFailure() {
        expectProfileRegistration(TEST_TENANT_ID)
                .andRespond(withException(new SocketTimeoutException(UPSTREAM_DETAILS)));

        assertInvalidResponse(REGISTRATION_FAILURE_MESSAGE);
    }

    @Test
    void testWhenResponseContentTypeUnsupported_thenReportSafeServiceFailure() {
        expectProfileRegistration(TEST_TENANT_ID)
                .andRespond(withStatus(HttpStatus.CREATED).body(REGISTERED_USER_RESPONSE)
                        .contentType(MediaType.TEXT_PLAIN));

        assertInvalidResponse(REGISTRATION_FAILURE_MESSAGE);
    }

    private ResponseActions expectProfileRegistration(UUID tenantId) {
        return expectRegistrationRequest(PROFILE_REQUEST_TEMPLATE.formatted(tenantId, TEST_EMAIL, TEST_PASSWORD,
                DISPLAY_NAME, GIVEN_NAME, FAMILY_NAME, PICTURE_URI));
    }

    private ResponseActions expectRegistrationRequest(String requestJson) {
        return server.expect(requestTo(REGISTRATION_ENDPOINT))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, TEST_AUTHORIZATION))
                .andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json(requestJson));
    }

    private void assertInvalidResponse(String expectedMessage) {
        var input = createProfileRegistrationInput();
        var exception = assertThrows(InvalidServiceResponseException.class,
                () -> userRegistrar.register(TEST_TENANT_ID, input));

        assertEquals(expectedMessage, exception.getMessage());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.getHttpStatus());
        assertEquals(SERVICE_ERROR_CODE, exception.getErrorCode());
        assertNull(exception.getCause());
    }

    private static UserRegistrationInput createProfileRegistrationInput() {
        return new UserRegistrationInput(TEST_EMAIL, TEST_PASSWORD, DISPLAY_NAME, GIVEN_NAME, FAMILY_NAME,
                PICTURE_URI, NESTED_METADATA);
    }

    private static UserRegistrationInput createMinimalRegistrationInput() {
        return new UserRegistrationInput(TEST_EMAIL, TEST_PASSWORD, null, null, null, null, Map.of());
    }
}
