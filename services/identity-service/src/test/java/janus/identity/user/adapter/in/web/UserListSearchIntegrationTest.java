package janus.identity.user.adapter.in.web;

import janus.identity.user.adapter.in.web.testhelper.UserListSearchTestConfig;
import janus.identity.user.application.port.out.UserRepository;
import janus.identity.user.application.port.usecase.PasswordCredentialUseCase;
import janus.identity.user.application.port.usecase.UserRegistrationUseCase;
import janus.identity.user.application.port.usecase.model.User;
import janus.identity.user.domain.type.UserStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static janus.common.security.authorization.JanusApiScope.USERS_READ;
import static janus.common.security.authorization.JanusApiScope.USERS_WRITE;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(UserController.class)
@Import(UserListSearchTestConfig.class)
public class UserListSearchIntegrationTest {

    private static final UUID FIRST_ID = UUID.fromString("082b2e68-ae79-40db-b88b-d75db7286df9");
    private static final UUID SECOND_ID = UUID.fromString("457b4264-e0ec-43cd-a11e-9b26da63538c");
    private static final UUID THIRD_ID = UUID.fromString("641b95b7-0694-4db4-b583-09a6979978f9");
    private static final UUID FOURTH_ID = UUID.fromString("ee2a98fd-b1dc-4555-9463-c5cfc2528b44");
    private static final UUID FIFTH_ID = UUID.fromString("d4065185-6d51-4362-b50c-b307d1a73948");
    private static final String ENDPOINT = "/api/v1/users";
    private static final String QUERY = "query";
    private static final String IDS = "$[*].id";
    private static final String ERROR = "$.error.errorCode";
    private static final String INVALID_REQUEST = "INVALID_REQUEST";
    private static final String INSUFFICIENT_SCOPE = "INSUFFICIENT_SCOPE";
    private static final String ADMIN_AUTHORITY = "ROLE_ADMIN";
    private static final String MEMBER_AUTHORITY = "ROLE_MEMBER";
    private static final String SCOPE_PREFIX = "SCOPE_";
    private static final String FIRST_EMAIL = "alex+admin@Example.test";
    private static final String SECOND_EMAIL = "blair@sample.test";
    private static final String THIRD_EMAIL = "jane@sample.test";
    private static final String FOURTH_EMAIL = "kai@sample.test";
    private static final String FIFTH_EMAIL = "orphan@unique.test";
    private static final String DISPLAY_NAME = "Visible Name";
    private static final String GIVEN_NAME = "Rowan";
    private static final String FAMILY_NAME = "River";
    private static final String SECOND_NAME = "Blair_100%";
    private static final String THIRD_GIVEN_NAME = "Jane";
    private static final String THIRD_FAMILY_NAME = "Doe";
    private static final String FOURTH_GIVEN_NAME = "Kai";
    private static final String FOURTH_FAMILY_NAME = "Stone";
    private static final String BLANK = " \t\u2003 ";
    private static final String EMPTY = "";
    private static final String PRIVATE_MARKER = "private-marker";
    private static final String METADATA_KEY = "internal";
    private static final String PRIVATE_PICTURE = "https://pictures.example.test/" + PRIVATE_MARKER;
    private static final String CHARACTER = "a";
    private static final String PADDING = " \u2003 ";
    private static final int MAX_LENGTH = 320;
    private static final int EXCESS_LENGTH = 321;
    private static final List<String> BLANK_QUERIES = Arrays.asList(null, EMPTY, BLANK);
    private static final List<UUID> ALL_IDS = List.of(FIRST_ID, SECOND_ID, THIRD_ID, FOURTH_ID, FIFTH_ID);

    @Autowired
    private MockMvc mockMvc;
    @MockitoBean
    private UserRepository repository;
    @MockitoBean
    private PasswordCredentialUseCase credentials;
    @MockitoBean
    private UserRegistrationUseCase registration;

    @BeforeEach
    void setUp() {
        authenticate(ADMIN_AUTHORITY, USERS_READ.value());
        when(repository.findAll()).thenReturn(List.of(
                user(FIRST_ID, UserStatus.ACTIVE, FIRST_EMAIL, DISPLAY_NAME, GIVEN_NAME, FAMILY_NAME),
                user(SECOND_ID, UserStatus.SUSPENDED, SECOND_EMAIL, SECOND_NAME, null, null),
                user(THIRD_ID, UserStatus.DISABLED, THIRD_EMAIL, null, THIRD_GIVEN_NAME, THIRD_FAMILY_NAME),
                user(FOURTH_ID, UserStatus.PENDING_ACTIVATION, FOURTH_EMAIL, BLANK, FOURTH_GIVEN_NAME, FOURTH_FAMILY_NAME),
                user(FIFTH_ID, UserStatus.ACTIVE, FIFTH_EMAIL, null, null, null)));
    }

    @AfterEach
    void releaseAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @MethodSource("searchCases")
    void testWhenQueryProvided_thenReturnOnlyMatchingUsersInExistingOrder(String query, List<UUID> expected) throws Exception {
        mockMvc.perform(get(ENDPOINT).param(QUERY, query)).andExpect(status().isOk())
                .andExpect(jsonPath(IDS).value(is(expected.stream().map(UUID::toString).toList())));

        verifyNoInteractions(credentials, registration);
    }

    @ParameterizedTest
    @FieldSource("BLANK_QUERIES")
    void testWhenQueryAbsentOrBlank_thenKeepAllUsersAndStatuses(String query) throws Exception {
        mockMvc.perform(get(ENDPOINT).param(QUERY, query)).andExpect(status().isOk())
                .andExpect(jsonPath(IDS).value(is(ALL_IDS.stream().map(UUID::toString).toList())));
    }

    @Test
    void testWhenQueryAtMaximumLengthWithPadding_thenAcceptNormalizedLength() throws Exception {
        mockMvc.perform(get(ENDPOINT).param(QUERY, PADDING + CHARACTER.repeat(MAX_LENGTH) + PADDING))
                .andExpect(status().isOk()).andExpect(jsonPath(IDS).isEmpty());
    }

    @Test
    void testWhenQueryTooLong_thenRejectBeforeLoadingUsers() throws Exception {
        mockMvc.perform(get(ENDPOINT).param(QUERY, CHARACTER.repeat(EXCESS_LENGTH)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath(ERROR).value(INVALID_REQUEST));

        verifyNoInteractions(repository, credentials, registration);
    }

    @Test
    void testWhenReadScopeMissing_thenSearchCannotBypassAuthorization() throws Exception {
        authenticate(ADMIN_AUTHORITY, USERS_WRITE.value());

        mockMvc.perform(get(ENDPOINT).param(QUERY, GIVEN_NAME)).andExpect(status().isForbidden())
                .andExpect(jsonPath(ERROR).value(INSUFFICIENT_SCOPE));

        verifyNoInteractions(repository);
    }

    @Test
    void testWhenCallerOrdinaryMember_thenDenySearchBeforeLoadingUsers() throws Exception {
        authenticate(MEMBER_AUTHORITY, USERS_READ.value());

        mockMvc.perform(get(ENDPOINT).param(QUERY, GIVEN_NAME)).andExpect(status().isForbidden());

        verifyNoInteractions(repository);
    }

    @Test
    void testWhenTenantHasNoUsers_thenReturnEmptySearchResults() throws Exception {
        when(repository.findAll()).thenReturn(List.of());

        mockMvc.perform(get(ENDPOINT).param(QUERY, GIVEN_NAME)).andExpect(status().isOk())
                .andExpect(jsonPath(IDS).isEmpty());
    }

    private void authenticate(String role, String scope) {
        SecurityContextHolder.getContext().setAuthentication(new PreAuthenticatedAuthenticationToken(FIRST_ID, null,
                List.of(new SimpleGrantedAuthority(role), new SimpleGrantedAuthority(SCOPE_PREFIX + scope))));
    }

    private static User user(UUID id, UserStatus status, String email, String displayName, String givenName, String familyName) {
        return User.builder().id(id).status(status).email(email).displayName(displayName).givenName(givenName)
                .familyName(familyName).pictureUri(PRIVATE_PICTURE).userMetadata(Map.of(METADATA_KEY, PRIVATE_MARKER))
                .systemMetadata(Map.of(METADATA_KEY, PRIVATE_MARKER)).build();
    }

    private static Stream<Arguments> searchCases() {
        return Stream.of(Arguments.of(" \u2003VISIBLE\u2003 ", List.of(FIRST_ID)),
                Arguments.of(" ALEX+ADMIN@EXAMPLE ", List.of(FIRST_ID)),
                Arguments.of(" rOwAn ", List.of(FIRST_ID)),
                Arguments.of(" RIVER ", List.of(FIRST_ID)),
                Arguments.of(" JANE DOE ", List.of(THIRD_ID)),
                Arguments.of(" KAI STONE ", List.of(FOURTH_ID)),
                Arguments.of(" SAMPLE.TEST ", List.of(SECOND_ID, THIRD_ID, FOURTH_ID)),
                Arguments.of("orphan@unique", List.of(FIFTH_ID)),
                Arguments.of("%", List.of(SECOND_ID)),
                Arguments.of("_", List.of(SECOND_ID)),
                Arguments.of(".*", List.of()),
                Arguments.of("does-not-match", List.of()),
                Arguments.of(PRIVATE_MARKER, List.of()));
    }
}
