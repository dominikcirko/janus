package janus.common.filters;

import janus.common.TenantContext;
import janus.common.exceptionhandler.GlobalExceptionHandler;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.filters.testhelper.VerifiedUserAuthenticationFilterTestConfig;
import janus.common.security.authorization.MethodSecurityExceptionHandler;
import janus.common.security.authorization.testhelper.ScopeAccessTestController;
import janus.common.security.token.AccessTokenVerifier;
import janus.common.security.token.UserAuthorityResolver;
import janus.common.security.token.VerifiedAccessToken;
import janus.common.tenancy.TenantRole;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static janus.common.security.authorization.testhelper.ScopeAccessTestController.PROFILE_ENDPOINT;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.OTHER_USER_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_SUBJECT;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_USER_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.createVerifiedAccessToken;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ScopeAccessTestController.class)
@Import({VerifiedUserAuthenticationFilterTestConfig.class, GlobalExceptionHandler.class, MethodSecurityExceptionHandler.class})
public class VerifiedUserAuthenticationFilterIntegrationTest {

    private static final String TEST_ACCESS_TOKEN = "test-access-token";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String ROLE_PREFIX = "ROLE_";
    private static final String ERROR_CODE_PATH = "$.error.errorCode";
    private static final String ERROR_MESSAGE_PATH = "$.error.message";
    private static final String ERROR_STATUS_CODE_PATH = "$.error.statusCode";
    private static final String FORBIDDEN_ERROR_CODE = "FORBIDDEN";
    private static final String INVALID_ACCESS_TOKEN_CODE = "INVALID_ACCESS_TOKEN";
    private static final String ROLE_LOOKUP_FAILURE_MESSAGE = "Role lookup unavailable";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AccessTokenVerifier accessTokenVerifierMock;
    @MockitoBean
    private UserAuthorityResolver userAuthorityResolverMock;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testWhenUserHasReadScope_thenAllowOwnProfileWithoutAdminRole() throws Exception {
        var token = createVerifiedAccessToken();
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(token);
        resolveAuthorities(token);

        mockMvc.perform(get(PROFILE_ENDPOINT, TEST_USER_ID).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isOk())
                .andExpect(content().string(TEST_SUBJECT));

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertFalse(TenantContext.isBound());
    }

    @ParameterizedTest
    @EnumSource(value = TenantRole.class, names = {"ADMIN", "OWNER"})
    void testWhenAdministratorHasReadScope_thenAllowOtherProfile(TenantRole role) throws Exception {
        var token = createVerifiedAccessToken();
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(token);
        resolveAuthorities(token, role);

        mockMvc.perform(get(PROFILE_ENDPOINT, OTHER_USER_ID).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isOk())
                .andExpect(content().string(OTHER_USER_ID.toString()));

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenUserHasReadScopeWithoutAdminRole_thenDenyOtherProfile() throws Exception {
        var token = createVerifiedAccessToken();
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(token);
        resolveAuthorities(token);

        mockMvc.perform(get(PROFILE_ENDPOINT, OTHER_USER_ID).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(FORBIDDEN_ERROR_CODE));

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenAdminRolePresentWithoutScope_thenReturnInsufficientScope() throws Exception {
        var token = createVerifiedAccessToken(TEST_TENANT_ID, TEST_SUBJECT, Set.of());
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(token);
        resolveAuthorities(token, TenantRole.ADMIN);

        mockMvc.perform(get(PROFILE_ENDPOINT, OTHER_USER_ID).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                        "Bearer error=\"insufficient_scope\", scope=\"users:read\""))
                .andExpect(jsonPath(ERROR_CODE_PATH).value("INSUFFICIENT_SCOPE"));

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenRoleRemovedBetweenRequests_thenDenyNextRequestAndClearContext() throws Exception {
        var token = createVerifiedAccessToken();
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(token);
        var adminAuthorities = List.of(new SimpleGrantedAuthority(ROLE_PREFIX + TenantRole.ADMIN.name()));
        when(userAuthorityResolverMock.resolve(token, TEST_USER_ID))
                .thenAnswer(_ -> adminAuthorities)
                .thenAnswer(_ -> List.of());

        mockMvc.perform(get(PROFILE_ENDPOINT, OTHER_USER_ID).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isOk());
        assertNull(SecurityContextHolder.getContext().getAuthentication());

        mockMvc.perform(get(PROFILE_ENDPOINT, OTHER_USER_ID).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath(ERROR_CODE_PATH).value(FORBIDDEN_ERROR_CODE));

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenSubjectNotUserUuid_thenReturnUnauthorized() throws Exception {
        var token = createVerifiedAccessToken(TEST_TENANT_ID, "service-client", Set.of());
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(token);

        mockMvc.perform(get(PROFILE_ENDPOINT, TEST_USER_ID).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INVALID_ACCESS_TOKEN_CODE))
                .andExpect(jsonPath(ERROR_MESSAGE_PATH).value("Access token subject must be a user UUID"));

        verifyNoInteractions(userAuthorityResolverMock);
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenAuthorityLookupFails_thenReturnBadGatewayAndClearContext() throws Exception {
        var token = createVerifiedAccessToken();
        when(accessTokenVerifierMock.verify(TEST_ACCESS_TOKEN)).thenReturn(token);
        when(userAuthorityResolverMock.resolve(token, TEST_USER_ID))
                .thenThrow(new InvalidServiceResponseException(ROLE_LOOKUP_FAILURE_MESSAGE));

        mockMvc.perform(get(PROFILE_ENDPOINT, TEST_USER_ID).header(HttpHeaders.AUTHORIZATION, BEARER_PREFIX + TEST_ACCESS_TOKEN))
                .andExpect(status().isBadGateway())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(ERROR_CODE_PATH).value("INVALID_SERVICE_RESPONSE"))
                .andExpect(jsonPath(ERROR_STATUS_CODE_PATH).value(HttpStatus.BAD_GATEWAY.value()));

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertFalse(TenantContext.isBound());
    }

    private void resolveAuthorities(VerifiedAccessToken token, TenantRole... roles) {
        var authorities = Arrays.stream(roles)
                .map(role -> new SimpleGrantedAuthority(ROLE_PREFIX + role.name())).toList();
        when(userAuthorityResolverMock.resolve(token, TEST_USER_ID)).thenAnswer(_ -> {
            assertEquals(TEST_TENANT_ID, TenantContext.currentTenantId());
            return authorities;
        });
    }
}
