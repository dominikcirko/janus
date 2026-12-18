package janus.common.security.authorization;

import janus.common.exceptionhandler.GlobalExceptionHandler;
import janus.common.exceptionhandler.MethodSecurityExceptionHandler;
import janus.common.security.authorization.testhelper.ScopeAccessTestConfig;
import janus.common.security.authorization.testhelper.ScopeAccessTestController;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Arrays;
import java.util.UUID;

import static janus.common.security.authorization.testhelper.ScopeAccessTestController.PASSWORD_RESET_ENDPOINT;
import static janus.common.security.authorization.testhelper.ScopeAccessTestController.PROFILE_ENDPOINT;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ScopeAccessTestController.class)
@Import({ScopeAccessTestConfig.class, MethodSecurityExceptionHandler.class, GlobalExceptionHandler.class})
public class ScopeAccessIntegrationTest {

    private static final String MEMBER_AUTHORITY = "ROLE_MEMBER";
    private static final String USERS_READ_AUTHORITY = "SCOPE_users:read";
    private static final String FORBIDDEN_ERROR_CODE = "FORBIDDEN";
    private static final String USERS_READ_SCOPE_CHALLENGE = "Bearer error=\"insufficient_scope\", scope=\"users:read\"";
    private static final String INSUFFICIENT_SCOPE_ERROR_CODE = "INSUFFICIENT_SCOPE";
    private static final String ADMIN_AUTHORITY = "ROLE_ADMIN";
    private static final String USERS_WRITE_AUTHORITY = "SCOPE_users:write";
    private static final String PASSWORDS_RESET_AUTHORITY = "SCOPE_passwords:reset";

    private static final UUID TEST_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID OTHER_USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");

    private static final String SUCCESS_PATH = "$.success";
    private static final String ERROR_CODE_PATH = "$.error.errorCode";
    private static final String ERROR_MESSAGE_PATH = "$.error.message";
    private static final String ERROR_STATUS_CODE_PATH = "$.error.statusCode";
    private static final String REQUEST_PATH = "$.path";

    @Autowired
    private MockMvc mockMvc;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void testWhenMemberHasReadScope_thenAllowOwnProfile() throws Exception {
        authenticate(MEMBER_AUTHORITY, USERS_READ_AUTHORITY);

        mockMvc.perform(get(PROFILE_ENDPOINT, TEST_USER_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(TEST_USER_ID.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "OWNER"})
    void testWhenAdministratorHasReadScope_thenAllowOtherProfile(String role) throws Exception {
        authenticate("ROLE_" + role, USERS_READ_AUTHORITY);

        mockMvc.perform(get(PROFILE_ENDPOINT, OTHER_USER_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(OTHER_USER_ID.toString()));
    }

    @Test
    void testWhenMemberHasReadScope_thenDenyOtherProfileWithoutScopeChallenge() throws Exception {
        authenticate(MEMBER_AUTHORITY, USERS_READ_AUTHORITY);

        mockMvc.perform(get(PROFILE_ENDPOINT, OTHER_USER_ID))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(SUCCESS_PATH).value(false))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(FORBIDDEN_ERROR_CODE))
                .andExpect(jsonPath(ERROR_MESSAGE_PATH).value("Access denied"))
                .andExpect(jsonPath(ERROR_STATUS_CODE_PATH).value(HttpStatus.FORBIDDEN.value()));
    }

    @Test
    void testWhenMemberLacksReadScope_thenDenyOwnProfileWithScopeChallenge() throws Exception {
        authenticate(MEMBER_AUTHORITY);

        mockMvc.perform(get(PROFILE_ENDPOINT, TEST_USER_ID))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                        USERS_READ_SCOPE_CHALLENGE))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath(SUCCESS_PATH).value(false))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INSUFFICIENT_SCOPE_ERROR_CODE))
                .andExpect(jsonPath(ERROR_MESSAGE_PATH).value("Access token is missing required scope: users:read"))
                .andExpect(jsonPath(ERROR_STATUS_CODE_PATH).value(HttpStatus.FORBIDDEN.value()))
                .andExpect(jsonPath(REQUEST_PATH).value("/test-scopes/users/" + TEST_USER_ID));
    }

    @Test
    void testWhenAdministratorHasOnlyWriteScope_thenDenyProfileWithReadScopeChallenge() throws Exception {
        authenticate(ADMIN_AUTHORITY, USERS_WRITE_AUTHORITY);

        mockMvc.perform(get(PROFILE_ENDPOINT, OTHER_USER_ID))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                        USERS_READ_SCOPE_CHALLENGE))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INSUFFICIENT_SCOPE_ERROR_CODE));
    }

    @Test
    void testWhenAdministratorLacksResetScope_thenReturnPasswordResetScopeChallenge() throws Exception {
        authenticate(ADMIN_AUTHORITY, USERS_WRITE_AUTHORITY);

        mockMvc.perform(post(PASSWORD_RESET_ENDPOINT, OTHER_USER_ID))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                        "Bearer error=\"insufficient_scope\", scope=\"passwords:reset\""))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(INSUFFICIENT_SCOPE_ERROR_CODE))
                .andExpect(jsonPath(ERROR_MESSAGE_PATH).value("Access token is missing required scope: passwords:reset"));
    }

    @Test
    void testWhenMemberHasResetScope_thenDenyResetWithoutScopeChallenge() throws Exception {
        authenticate(MEMBER_AUTHORITY, PASSWORDS_RESET_AUTHORITY);

        mockMvc.perform(post(PASSWORD_RESET_ENDPOINT, OTHER_USER_ID))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(ERROR_CODE_PATH).value(FORBIDDEN_ERROR_CODE));
    }

    @Test
    void testWhenAdministratorHasResetScope_thenAllowReset() throws Exception {
        authenticate(ADMIN_AUTHORITY, PASSWORDS_RESET_AUTHORITY);

        mockMvc.perform(post(PASSWORD_RESET_ENDPOINT, OTHER_USER_ID))
                .andExpect(status().isOk());
    }

    private void authenticate(String... authorities) {
        var grantedAuthorities = Arrays.stream(authorities)
                .map(SimpleGrantedAuthority::new)
                .toList();
        var authentication = new PreAuthenticatedAuthenticationToken(TEST_USER_ID, null, grantedAuthorities);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
    }
}
