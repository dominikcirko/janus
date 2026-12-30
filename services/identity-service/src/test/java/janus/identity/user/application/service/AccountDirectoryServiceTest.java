package janus.identity.user.application.service;

import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.identity.user.application.mapper.UserMapper;
import janus.identity.user.application.port.out.UserRepository;
import janus.identity.user.domain.type.UserStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static janus.identity.user.testdata.AccountDirectoryTestDataFactory.DISPLAY_NAME;
import static janus.identity.user.testdata.AccountDirectoryTestDataFactory.EMAIL;
import static janus.identity.user.testdata.AccountDirectoryTestDataFactory.createAccount;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class AccountDirectoryServiceTest {

    private static final UUID ACTIVE_ID = UUID.fromString("d6f757de-0436-4efc-9741-b50672df9b96");
    private static final UUID INACTIVE_ID = UUID.fromString("64e7e293-6110-4ee9-81fd-cb768697d2bf");
    private static final String EMPTY = "";
    private static final String WHITESPACE = " \t\n\u2003 ";
    private static final String SEARCH = "member";
    private static final String SEARCH_PATTERN = "%member%";
    private static final String OTHER_EMAIL = "inactive@example.test";
    private static final String QUERY_CHARACTER = "a";
    private static final String WILDCARD = "%";
    private static final int MAX_QUERY_LENGTH = 320;
    private static final int EXCESS_QUERY_LENGTH = 321;
    private static final List<String> BLANK_QUERIES = Arrays.asList(null, EMPTY, WHITESPACE);
    private static final List<UserStatus> INACTIVE_STATUSES =
            List.of(UserStatus.PENDING_ACTIVATION, UserStatus.SUSPENDED, UserStatus.DISABLED);

    @Mock
    private UserRepository repositoryMock;

    private final UserMapper mapper = Mappers.getMapper(UserMapper.class);
    private AccountDirectoryService service;

    @BeforeEach
    void setUp() {
        service = new AccountDirectoryService(repositoryMock, mapper);
    }

    @ParameterizedTest
    @MethodSource("invalidIdSets")
    void testWhenIdSetMissingOrContainsNull_thenRejectLookupAndSearchWithoutQuerying(Set<UUID> ids) {
        assertThrows(InvalidRequestException.class, () -> service.findAccounts(ids, null, false));
        assertThrows(InvalidRequestException.class, () -> service.searchAccounts(ids, SEARCH));

        verifyNoInteractions(repositoryMock);
    }

    @Test
    void testWhenLookupIdsEmpty_thenReturnEmptyWithoutQuerying() {
        assertTrue(service.findAccounts(Set.of(), null, false).isEmpty());
        assertTrue(service.findAccounts(Set.of(), SEARCH, true).isEmpty());

        verifyNoInteractions(repositoryMock);
    }

    @ParameterizedTest
    @FieldSource("INACTIVE_STATUSES")
    void testWhenProfilesRequested_thenKeepInactiveAccountsUnlessActiveOnlyRequested(UserStatus status) {
        var active = createAccount(ACTIVE_ID, UserStatus.ACTIVE, EMAIL, DISPLAY_NAME);
        var inactive = createAccount(INACTIVE_ID, status, OTHER_EMAIL, DISPLAY_NAME);
        var ids = Set.of(ACTIVE_ID, INACTIVE_ID);
        when(repositoryMock.findByIds(ids)).thenReturn(List.of(active, inactive));

        assertEquals(List.of(mapper.toOutput(active), mapper.toOutput(inactive)), service.findAccounts(ids, null, false));
        assertEquals(List.of(mapper.toOutput(active)), service.findAccounts(ids, null, true));
    }

    @ParameterizedTest
    @FieldSource("BLANK_QUERIES")
    void testWhenGlobalSearchQueryAbsentOrBlank_thenReturnNoCandidates(String query) {
        assertTrue(service.searchAccounts(Set.of(), query).isEmpty());

        verifyNoInteractions(repositoryMock);
    }

    @Test
    void testWhenLookupQueryBlank_thenReturnNoCandidatesInsteadOfAllProfiles() {
        assertTrue(service.findAccounts(Set.of(ACTIVE_ID), WHITESPACE, false).isEmpty());

        verifyNoInteractions(repositoryMock);
    }

    @ParameterizedTest
    @MethodSource("searchPatterns")
    void testWhenSearchQuerySupplied_thenNormalizeAndEscapeBothSearchPaths(String query, String pattern) {
        var active = createAccount(ACTIVE_ID, UserStatus.ACTIVE, EMAIL, DISPLAY_NAME);
        var ids = Set.of(ACTIVE_ID);
        when(repositoryMock.searchActiveAccounts(ids, pattern)).thenReturn(List.of(active));
        when(repositoryMock.searchActiveAccountsExcluding(Set.of(), pattern)).thenReturn(List.of(active));

        assertEquals(List.of(mapper.toOutput(active)), service.findAccounts(ids, query, false));
        assertEquals(List.of(mapper.toOutput(active)), service.searchAccounts(Set.of(), query));
    }

    @Test
    void testWhenSearchQueryTooLong_thenRejectBothPathsBeforeRepositoryAccess() {
        var query = QUERY_CHARACTER.repeat(EXCESS_QUERY_LENGTH);

        assertThrows(InvalidRequestException.class, () -> service.findAccounts(Set.of(ACTIVE_ID), query, true));
        assertThrows(InvalidRequestException.class, () -> service.searchAccounts(Set.of(), query));

        verifyNoInteractions(repositoryMock);
    }

    @Test
    void testWhenMissingAccountsRequested_thenReturnOnlyExistingProfiles() {
        var active = createAccount(ACTIVE_ID, UserStatus.ACTIVE, EMAIL, DISPLAY_NAME);
        var ids = Set.of(ACTIVE_ID, INACTIVE_ID);
        when(repositoryMock.findByIds(ids)).thenReturn(List.of(active));

        assertEquals(List.of(mapper.toOutput(active)), service.findAccounts(ids, null, false));
    }

    private static Stream<Arguments> invalidIdSets() {
        return Stream.of(Arguments.of((Set<UUID>) null), Arguments.of(new HashSet<>(Arrays.asList(ACTIVE_ID, null))));
    }

    private static Stream<Arguments> searchPatterns() {
        var maximumQuery = QUERY_CHARACTER.repeat(MAX_QUERY_LENGTH);
        return Stream.of(Arguments.of(" \u2003MeMbEr\u2003 ", SEARCH_PATTERN),
                Arguments.of(" A!%_B ", "%a!!!%!_b%"),
                Arguments.of(maximumQuery, WILDCARD + maximumQuery + WILDCARD));
    }
}
