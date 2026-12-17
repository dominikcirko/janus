package janus.identity.user.adapter.in.web.security;

import janus.common.TenantContext;
import janus.common.config.web.ExceptionHandlingConfig;
import janus.identity.user.adapter.in.web.InternalAuthenticationController;
import janus.identity.user.adapter.in.web.InternalRegistrationController;
import janus.identity.user.adapter.in.web.dto.InternalAuthenticationRequest;
import janus.identity.user.adapter.in.web.dto.InternalRegistrationRequest;
import janus.identity.user.adapter.in.web.mapper.UserWebMapper;
import janus.identity.user.adapter.in.web.security.testhelper.InternalCredentialAuthenticationFilterTestConfig;
import janus.identity.user.application.port.usecase.PasswordCredentialUseCase;
import janus.identity.user.application.port.usecase.UserRegistrationUseCase;
import janus.identity.user.testdata.UserTestDataFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;
import java.util.UUID;

import static janus.identity.user.testdata.UserTestDataFactory.TEST_EMAIL;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_PASSWORD;
import static janus.identity.user.testdata.UserTestDataFactory.TEST_USER_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({InternalAuthenticationController.class, InternalRegistrationController.class})
@Import({InternalCredentialAuthenticationFilterTestConfig.class, ExceptionHandlingConfig.class})
@TestPropertySource(properties = "janus.security.credential-verification-service-token=test-service-token")
public class InternalCredentialAuthenticationFilterIntegrationTest {

    private static final UUID TEST_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final String SERVICE_AUTHORIZATION = "Bearer test-service-token";
    private static final String BEARER_SCHEME = "Bearer";
    private static final String WRONG_AUTHORIZATION = "Bearer wrong-service-token";
    private static final String NO_STORE = "no-store";
    private static final String MALFORMED_REQUEST = "{";
    private static final String USER_ID_PATH = "$.userId";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private PasswordCredentialUseCase passwordCredentialUseCaseMock;
    @MockitoBean
    private UserRegistrationUseCase registrationUseCaseMock;
    @MockitoBean
    private UserWebMapper userWebMapperMock;

    @AfterEach
    void tearDown() {
        assertFalse(TenantContext.isBound());
    }

    @ParameterizedTest
    @ValueSource(strings = {InternalAuthenticationController.PATH, InternalRegistrationController.PATH})
    void testWhenServiceAuthorizationMissing_thenRejectBeforeParsingBody(String path) throws Exception {
        mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(MALFORMED_REQUEST))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, BEARER_SCHEME))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(content().string(""));

        verifyNoInteractions(passwordCredentialUseCaseMock, registrationUseCaseMock, userWebMapperMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {InternalAuthenticationController.PATH, InternalRegistrationController.PATH})
    void testWhenServiceAuthorizationWrong_thenRejectBeforeParsingBody(String path) throws Exception {
        mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, WRONG_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(MALFORMED_REQUEST))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, BEARER_SCHEME))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(content().string(""));

        verifyNoInteractions(passwordCredentialUseCaseMock, registrationUseCaseMock, userWebMapperMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {InternalAuthenticationController.PATH, InternalRegistrationController.PATH})
    void testWhenServiceAuthorizationDuplicated_thenRejectBeforeParsingBody(String path) throws Exception {
        mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(MALFORMED_REQUEST))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, BEARER_SCHEME))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(content().string(""));

        verifyNoInteractions(passwordCredentialUseCaseMock, registrationUseCaseMock, userWebMapperMock);
    }

    @ParameterizedTest
    @ValueSource(strings = {InternalAuthenticationController.PATH, InternalRegistrationController.PATH})
    void testWhenServiceAuthorizedButBodyMalformed_thenReturnBadRequestWithoutBearerChallenge(String path)
            throws Exception {
        mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(MALFORMED_REQUEST))
                .andExpect(status().isBadRequest())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE));

        verifyNoInteractions(passwordCredentialUseCaseMock, registrationUseCaseMock, userWebMapperMock);
    }

    @Test
    void testWhenServiceAuthorized_thenReachAuthenticationControllerAndBindRequestedTenant() throws Exception {
        var request = new InternalAuthenticationRequest(TEST_TENANT_ID, TEST_EMAIL, TEST_PASSWORD);
        when(passwordCredentialUseCaseMock.authenticate(TEST_EMAIL, TEST_PASSWORD)).thenAnswer(_ -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            return Optional.of(TEST_USER_ID);
        });

        mockMvc.perform(post(InternalAuthenticationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(USER_ID_PATH).value(TEST_USER_ID.toString()));

        verify(passwordCredentialUseCaseMock).authenticate(TEST_EMAIL, TEST_PASSWORD);
        verifyNoInteractions(registrationUseCaseMock, userWebMapperMock);
    }

    @Test
    void testWhenUserCredentialsRejected_thenReturnForbiddenWithoutServiceCredentialChallenge() throws Exception {
        var request = new InternalAuthenticationRequest(TEST_TENANT_ID, TEST_EMAIL, TEST_PASSWORD);
        when(passwordCredentialUseCaseMock.authenticate(TEST_EMAIL, TEST_PASSWORD)).thenReturn(Optional.empty());

        mockMvc.perform(post(InternalAuthenticationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(content().string(""));

        verify(passwordCredentialUseCaseMock).authenticate(TEST_EMAIL, TEST_PASSWORD);
        verifyNoInteractions(registrationUseCaseMock, userWebMapperMock);
    }

    @Test
    void testWhenServiceAuthorized_thenReachRegistrationControllerAndBindRequestedTenant() throws Exception {
        var input = UserTestDataFactory.createValidInput();
        var request = new InternalRegistrationRequest(TEST_TENANT_ID, input.email(), input.password(),
                input.displayName(), input.givenName(), input.familyName(), input.pictureUri(), input.userMetadata());
        var output = UserTestDataFactory.createActiveOutput(TEST_USER_ID);
        when(userWebMapperMock.toCreateInput(request)).thenReturn(input);
        when(registrationUseCaseMock.registerUser(input)).thenAnswer(_ -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            return output;
        });

        mockMvc.perform(post(InternalRegistrationController.PATH)
                        .header(HttpHeaders.AUTHORIZATION, SERVICE_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(USER_ID_PATH).value(TEST_USER_ID.toString()));

        verify(registrationUseCaseMock).registerUser(input);
        verifyNoInteractions(passwordCredentialUseCaseMock);
    }
}
