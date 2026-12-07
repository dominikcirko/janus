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
        authenticate("ROLE_MEMBER", "SCOPE_users:read");

        mockMvc.perform(get(PROFILE_ENDPOINT, TEST_USER_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(TEST_USER_ID.toString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "OWNER"})
    void testWhenAdministratorHasReadScope_thenAllowOtherProfile(String role) throws Exception {
        authenticate("ROLE_" + role, "SCOPE_users:read");

        mockMvc.perform(get(PROFILE_ENDPOINT, OTHER_USER_ID))
                .andExpect(status().isOk())
                .andExpect(content().string(OTHER_USER_ID.toString()));
    }

    @Test
    void testWhenMemberHasReadScope_thenDenyOtherProfileWithoutScopeChallenge() throws Exception {
        authenticate("ROLE_MEMBER", "SCOPE_users:read");

        mockMvc.perform(get(PROFILE_ENDPOINT, OTHER_USER_ID))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(SUCCESS_PATH).value(false))
                .andExpect(jsonPath(ERROR_CODE_PATH).value("FORBIDDEN"))
                .andExpect(jsonPath(ERROR_MESSAGE_PATH).value("Access denied"))
                .andExpect(jsonPath(ERROR_STATUS_CODE_PATH).value(HttpStatus.FORBIDDEN.value()));
    }

    @Test
    void testWhenMemberLacksReadScope_thenDenyOwnProfileWithScopeChallenge() throws Exception {
        authenticate("ROLE_MEMBER");

        mockMvc.perform(get(PROFILE_ENDPOINT, TEST_USER_ID))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                        "Bearer error=\"insufficient_scope\", scope=\"users:read\""))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath(SUCCESS_PATH).value(false))
                .andExpect(jsonPath(ERROR_CODE_PATH).value("INSUFFICIENT_SCOPE"))
                .andExpect(jsonPath(ERROR_MESSAGE_PATH).value("Access token is missing required scope: users:read"))
                .andExpect(jsonPath(ERROR_STATUS_CODE_PATH).value(HttpStatus.FORBIDDEN.value()))
                .andExpect(jsonPath(REQUEST_PATH).value("/test-scopes/users/" + TEST_USER_ID));
    }

    @Test
    void testWhenAdministratorHasOnlyWriteScope_thenDenyProfileWithReadScopeChallenge() throws Exception {
        authenticate("ROLE_ADMIN", "SCOPE_users:write");

        mockMvc.perform(get(PROFILE_ENDPOINT, OTHER_USER_ID))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                        "Bearer error=\"insufficient_scope\", scope=\"users:read\""))
                .andExpect(jsonPath(ERROR_CODE_PATH).value("INSUFFICIENT_SCOPE"));
    }

    @Test
    void testWhenAdministratorLacksResetScope_thenReturnPasswordResetScopeChallenge() throws Exception {
        authenticate("ROLE_ADMIN", "SCOPE_users:write");

        mockMvc.perform(post(PASSWORD_RESET_ENDPOINT, OTHER_USER_ID))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                        "Bearer error=\"insufficient_scope\", scope=\"passwords:reset\""))
                .andExpect(jsonPath(ERROR_CODE_PATH).value("INSUFFICIENT_SCOPE"))
                .andExpect(jsonPath(ERROR_MESSAGE_PATH).value("Access token is missing required scope: passwords:reset"));
    }

    @Test
    void testWhenMemberHasResetScope_thenDenyResetWithoutScopeChallenge() throws Exception {
        authenticate("ROLE_MEMBER", "SCOPE_passwords:reset");

        mockMvc.perform(post(PASSWORD_RESET_ENDPOINT, OTHER_USER_ID))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE))
                .andExpect(jsonPath(ERROR_CODE_PATH).value("FORBIDDEN"));
    }

    @Test
    void testWhenAdministratorHasResetScope_thenAllowReset() throws Exception {
        authenticate("ROLE_ADMIN", "SCOPE_passwords:reset");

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
