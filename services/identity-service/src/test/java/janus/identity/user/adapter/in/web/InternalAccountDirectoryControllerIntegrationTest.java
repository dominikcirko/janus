package janus.identity.user.adapter.in.web;

import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.ServiceUnavailableException;
import janus.common.identity.dto.AccountLookupRequest;
import janus.common.identity.dto.AccountSearchRequest;
import janus.identity.user.adapter.in.web.testhelper.AccountDirectoryWebTestConfig;
import janus.identity.user.application.mapper.UserMapper;
import janus.identity.user.application.port.usecase.AccountDirectoryUseCase;
import janus.identity.user.domain.type.UserStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.mapstruct.factory.Mappers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static janus.identity.user.testdata.AccountDirectoryTestDataFactory.DISPLAY_NAME;
import static janus.identity.user.testdata.AccountDirectoryTestDataFactory.EMAIL;
import static janus.identity.user.testdata.AccountDirectoryTestDataFactory.PICTURE_URI;
import static janus.identity.user.testdata.AccountDirectoryTestDataFactory.createAccount;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(InternalAccountDirectoryController.class)
@Import(AccountDirectoryWebTestConfig.class)
@TestPropertySource(properties = {
        "janus.dashboard.account-tenant-id=1b3d8d85-93fb-4c62-9edf-a9050d844880",
        "janus.security.audience=identity-directory-test",
        "janus.security.tenant-issuer-service-url=https://tenancy.example.test",
        "janus.security.tenant-issuer-service-token=account-directory-test-token",
        "janus.security.protected-paths[0]=/api/*"
})
public class InternalAccountDirectoryControllerIntegrationTest {

    private static final UUID DASHBOARD_TENANT = UUID.fromString("1b3d8d85-93fb-4c62-9edf-a9050d844880");
    private static final UUID OUTER_TENANT = UUID.fromString("316ce590-a103-4bf1-91fa-bc0873c5a907");
    private static final UUID USER_ID = UUID.fromString("b8eb71f1-e67c-4381-aebc-2728b536c0b9");
    private static final UUID EXCLUDED_ID = UUID.fromString("ee2d77f3-3706-4b13-83e4-fd7bc6513887");
    private static final String LOOKUP_PATH = "/internal/accounts/lookup";
    private static final String SEARCH_PATH = "/internal/accounts/search";
    private static final String AUTHORIZATION = "Bearer account-directory-test-token";
    private static final String WRONG_AUTHORIZATION = "Bearer credential-verification-test-token";
    private static final String BEARER = "Bearer";
    private static final String NO_STORE = "no-store";
    private static final String EMPTY = "";
    private static final String MALFORMED_JSON = "{";
    private static final String QUERY = " MeMbEr ";
    private static final String FAILURE_MESSAGE = "Directory backend unavailable";
    private static final String ACTIVE_PATH = "$[0].active";
    private static final String API_ERROR_PATH = "$.error.errorCode";
    private static final String SERVICE_UNAVAILABLE = "SERVICE_UNAVAILABLE";
    private static final String PROFILE_JSON = """
            [{"userId":"%s","displayName":"%s","email":"%s","pictureUri":"%s","active":true}]
            """.formatted(USER_ID, DISPLAY_NAME, EMAIL, PICTURE_URI);
    private static final List<String> PATHS = List.of(LOOKUP_PATH, SEARCH_PATH);
    private static final List<UserStatus> INACTIVE_STATUSES =
            List.of(UserStatus.PENDING_ACTIVATION, UserStatus.SUSPENDED, UserStatus.DISABLED);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private AccountDirectoryUseCase accountsMock;

    private final UserMapper mapper = Mappers.getMapper(UserMapper.class);

    @AfterEach
    void verifyTenantReleased() {
        assertFalse(TenantContext.isBound());
    }

    @ParameterizedTest
    @FieldSource("PATHS")
    void testWhenServiceCredentialMissing_thenRejectBeforeBodyParsing(String path) throws Exception {
        mockMvc.perform(post(path).contentType(MediaType.APPLICATION_JSON).content(MALFORMED_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, BEARER))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(content().string(EMPTY));

        verifyNoInteractions(accountsMock);
    }

    @ParameterizedTest
    @FieldSource("PATHS")
    void testWhenOtherInternalCredentialUsed_thenRejectBeforeBodyParsing(String path) throws Exception {
        mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, WRONG_AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(MALFORMED_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, BEARER))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE));

        verifyNoInteractions(accountsMock);
    }

    @ParameterizedTest
    @FieldSource("PATHS")
    void testWhenAuthorizationDuplicated_thenRejectBeforeBodyParsing(String path) throws Exception {
        mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION, AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(MALFORMED_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, BEARER));

        verifyNoInteractions(accountsMock);
    }

    @ParameterizedTest
    @FieldSource("PATHS")
    void testWhenServiceAuthorizedButJsonMalformed_thenReportBadRequest(String path) throws Exception {
        mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(MALFORMED_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE));

        verifyNoInteractions(accountsMock);
    }

    @Test
    void testWhenLookupAuthorized_thenBindConfiguredDashboardTenantAndExposeOnlyAccountSummary() throws Exception {
        var output = mapper.toOutput(createAccount(USER_ID, UserStatus.ACTIVE, EMAIL, DISPLAY_NAME));
        when(accountsMock.findAccounts(Set.of(USER_ID), null, false)).thenAnswer(_ -> {
            assertEquals(DASHBOARD_TENANT, TenantContext.currentTenantId());
            return List.of(output);
        });
        var body = objectMapper.writeValueAsString(new AccountLookupRequest(Set.of(USER_ID), null, false));

        TenantContext.callWithTenant(OUTER_TENANT, () -> {
            mockMvc.perform(post(LOOKUP_PATH).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                    .andExpect(content().json(PROFILE_JSON, JsonCompareMode.STRICT));
            assertEquals(OUTER_TENANT, TenantContext.currentTenantId());
            return null;
        });
    }

    @Test
    void testWhenSearchAuthorized_thenBindDashboardTenantAndPassQueryAndExcludedIds() throws Exception {
        var output = mapper.toOutput(createAccount(USER_ID, UserStatus.ACTIVE, EMAIL, DISPLAY_NAME));
        when(accountsMock.searchAccounts(Set.of(EXCLUDED_ID), QUERY)).thenAnswer(_ -> {
            assertEquals(DASHBOARD_TENANT, TenantContext.currentTenantId());
            return List.of(output);
        });
        var request = new AccountSearchRequest(Set.of(EXCLUDED_ID), QUERY);

        mockMvc.perform(post(SEARCH_PATH).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                .andExpect(content().json(PROFILE_JSON, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @FieldSource("INACTIVE_STATUSES")
    void testWhenExistingProfileInactive_thenReportInactiveInsteadOfHidingIt(UserStatus accountStatus) throws Exception {
        var output = mapper.toOutput(createAccount(USER_ID, accountStatus, EMAIL, DISPLAY_NAME));
        when(accountsMock.findAccounts(Set.of(USER_ID), null, false)).thenReturn(List.of(output));

        mockMvc.perform(post(LOOKUP_PATH).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(
                                new AccountLookupRequest(Set.of(USER_ID), null, false))))
                .andExpect(status().isOk()).andExpect(jsonPath(ACTIVE_PATH).value(false));
    }

    @ParameterizedTest
    @FieldSource("PATHS")
    void testWhenDirectoryFails_thenReturnServiceErrorAndRestoreOuterTenant(String path) throws Exception {
        var failure = new ServiceUnavailableException(FAILURE_MESSAGE);
        when(accountsMock.findAccounts(Set.of(USER_ID), null, false)).thenAnswer(_ -> {
            assertEquals(DASHBOARD_TENANT, TenantContext.currentTenantId());
            throw failure;
        });
        when(accountsMock.searchAccounts(Set.of(EXCLUDED_ID), QUERY)).thenAnswer(_ -> {
            assertEquals(DASHBOARD_TENANT, TenantContext.currentTenantId());
            throw failure;
        });
        Object request = path.equals(LOOKUP_PATH) ? new AccountLookupRequest(Set.of(USER_ID), null, false)
                : new AccountSearchRequest(Set.of(EXCLUDED_ID), QUERY);
        var body = objectMapper.writeValueAsString(request);

        TenantContext.callWithTenant(OUTER_TENANT, () -> {
            mockMvc.perform(post(path).header(HttpHeaders.AUTHORIZATION, AUTHORIZATION)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(header().string(HttpHeaders.CACHE_CONTROL, NO_STORE))
                    .andExpect(jsonPath(API_ERROR_PATH).value(SERVICE_UNAVAILABLE));
            assertEquals(OUTER_TENANT, TenantContext.currentTenantId());
            return null;
        });
    }
}
