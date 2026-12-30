package janus.identity.user.application.service;

import janus.common.TenantContext;
import janus.common.identity.dto.AccountLookupRequest;
import janus.common.identity.dto.AccountSearchRequest;
import janus.identity.properties.DashboardAccountProperties;
import janus.identity.user.adapter.in.web.InternalAccountDirectoryController;
import janus.identity.user.adapter.in.web.mapper.UserWebMapper;
import janus.identity.user.application.port.out.UserRepository;
import janus.identity.user.application.port.usecase.model.User;
import janus.identity.user.application.service.testhelper.AccountDirectoryPersistenceTestConfig;
import janus.identity.user.domain.type.UserStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.mapstruct.factory.Mappers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.repository.config.BootstrapMode;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static java.util.stream.Collectors.toSet;
import static janus.identity.user.testdata.AccountDirectoryTestDataFactory.DISPLAY_NAME;
import static janus.identity.user.testdata.AccountDirectoryTestDataFactory.EMAIL;
import static janus.identity.user.testdata.AccountDirectoryTestDataFactory.createAccount;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(useDefaultFilters = false, bootstrapMode = BootstrapMode.LAZY)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import(AccountDirectoryPersistenceTestConfig.class)
public class AccountDirectoryPersistenceIntegrationTest {

    private static final String SECOND_EMAIL = "second@example.test";
    private static final String THIRD_EMAIL = "third@example.test";
    private static final String QUERY = " MeMbEr ";
    private static final String EMAIL_QUERY = " UNIQUE.EMAIL ";
    private static final String MATCHING_EMAIL = "unique.email@example.test";
    private static final String OTHER_NAME = "Unrelated name";
    private static final String LOWER_NAME = "alpha";
    private static final String UPPER_NAME = "ALPHA";
    private static final String LAST_NAME = "Zulu";
    private static final String FIRST_EMAIL = "a@example.test";
    private static final String LATER_EMAIL = "b@example.test";
    private static final String LITERAL_NAME = "Literal %s value";
    private static final String LITERAL_DECOY = "Literal X value";
    private static final String INDEXED_EMAIL = "member-%02d@example.test";
    private static final String INDEXED_NAME = "Member %02d";
    private static final String EARLY_EXCLUDED_EMAIL = "excluded-%02d@example.test";
    private static final String EARLY_EXCLUDED_NAME = "Member A%02d";
    private static final String LATE_ELIGIBLE_NAME = "Member Z%02d";
    private static final String EMPTY = "";
    private static final String BLANK_QUERY = " \t ";
    private static final String SORT_QUERY = "a";
    private static final int FIRST_INDEX = 0;
    private static final int RESULT_LIMIT = 20;
    private static final int EXCESS_RESULTS = 22;
    private static final int ELIGIBLE_RESULTS = 2;
    private static final List<String> LITERAL_QUERIES = List.of("%", "_", "!");
    private static final List<UserStatus> INACTIVE_STATUSES =
            List.of(UserStatus.PENDING_ACTIVATION, UserStatus.SUSPENDED, UserStatus.DISABLED);

    @Autowired
    private AccountDirectoryService accounts;
    @Autowired
    private UserRepository users;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void verifyTenantReleased() {
        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenKnownIdsIncludeOtherTenant_thenReturnOnlyCurrentTenantProfiles() {
        var tenant = UUID.randomUUID();
        var local = save(tenant, UserStatus.ACTIVE, EMAIL, DISPLAY_NAME);
        var foreign = save(UUID.randomUUID(), UserStatus.ACTIVE, SECOND_EMAIL, DISPLAY_NAME);
        var missing = UUID.randomUUID();

        var result = inTenant(tenant, () -> accounts.findAccounts(Set.of(local.getId(), foreign.getId(), missing), null, false));

        assertEquals(List.of(local.getId()), result.stream().map(account -> account.id()).toList());
        assertEquals(EMAIL, result.getFirst().email());
    }

    @ParameterizedTest
    @FieldSource("INACTIVE_STATUSES")
    void testWhenExistingProfileInactive_thenIncludeInLookupButExcludeFromActiveOnlyAndSearch(UserStatus status) {
        var tenant = UUID.randomUUID();
        var active = save(tenant, UserStatus.ACTIVE, EMAIL, DISPLAY_NAME);
        var inactive = save(tenant, status, SECOND_EMAIL, DISPLAY_NAME);
        var ids = Set.of(active.getId(), inactive.getId());

        var profiles = inTenant(tenant, () -> accounts.findAccounts(ids, null, false));
        var activeOnly = inTenant(tenant, () -> accounts.findAccounts(ids, null, true));
        var includedSearch = inTenant(tenant, () -> accounts.findAccounts(ids, QUERY, false));
        var globalSearch = inTenant(tenant, () -> accounts.searchAccounts(Set.of(), QUERY));

        assertEquals(ids, profiles.stream().map(account -> account.id()).collect(toSet()));
        assertEquals(List.of(active.getId()), activeOnly.stream().map(account -> account.id()).toList());
        assertEquals(List.of(active.getId()), includedSearch.stream().map(account -> account.id()).toList());
        assertEquals(List.of(active.getId()), globalSearch.stream().map(account -> account.id()).toList());
    }

    @Test
    void testWhenQueryMatchesEmailOnly_thenSearchWithinAllowedIdsAndExcludeForeignAccounts() {
        var tenant = UUID.randomUUID();
        var matching = save(tenant, UserStatus.ACTIVE, MATCHING_EMAIL, OTHER_NAME);
        var notAllowed = save(tenant, UserStatus.ACTIVE, SECOND_EMAIL, DISPLAY_NAME);
        var foreign = save(UUID.randomUUID(), UserStatus.ACTIVE, MATCHING_EMAIL, OTHER_NAME);
        var ids = Set.of(matching.getId(), foreign.getId());

        var result = inTenant(tenant, () -> accounts.findAccounts(ids, EMAIL_QUERY, true));
        var outsideAllowedIds = inTenant(tenant, () -> accounts.findAccounts(ids, QUERY, true));
        var all = inTenant(tenant, () -> accounts.searchAccounts(Set.of(notAllowed.getId()), EMAIL_QUERY));

        assertEquals(List.of(matching.getId()), result.stream().map(account -> account.id()).toList());
        assertTrue(outsideAllowedIds.isEmpty());
        assertEquals(List.of(matching.getId()), all.stream().map(account -> account.id()).toList());
    }

    @ParameterizedTest
    @FieldSource("LITERAL_QUERIES")
    void testWhenQueryContainsSqlWildcardOrEscape_thenMatchItLiterally(String query) {
        var tenant = UUID.randomUUID();
        var literal = save(tenant, UserStatus.ACTIVE, EMAIL, LITERAL_NAME.formatted(query));
        var decoy = save(tenant, UserStatus.ACTIVE, SECOND_EMAIL, LITERAL_DECOY);
        var ids = Set.of(literal.getId(), decoy.getId());

        var included = inTenant(tenant, () -> accounts.findAccounts(ids, query, true));
        var excluded = inTenant(tenant, () -> accounts.searchAccounts(Set.of(), query));

        assertEquals(List.of(literal.getId()), included.stream().map(account -> account.id()).toList());
        assertEquals(List.of(literal.getId()), excluded.stream().map(account -> account.id()).toList());
    }

    @Test
    void testWhenDisplayNameAbsent_thenFindAccountByEmailWithoutInventingName() {
        var tenant = UUID.randomUUID();
        var account = save(tenant, UserStatus.ACTIVE, MATCHING_EMAIL, null);

        var included = inTenant(tenant, () -> accounts.findAccounts(Set.of(account.getId()), EMAIL_QUERY, true));
        var global = inTenant(tenant, () -> accounts.searchAccounts(Set.of(), EMAIL_QUERY));

        assertEquals(List.of(account.getId()), included.stream().map(result -> result.id()).toList());
        assertEquals(List.of(account.getId()), global.stream().map(result -> result.id()).toList());
        assertNull(included.getFirst().displayName());
        assertNull(global.getFirst().displayName());
    }

    @Test
    void testWhenNamesDifferOnlyByCase_thenSortByLowercaseNameThenLowercaseEmail() {
        var tenant = UUID.randomUUID();
        var later = save(tenant, UserStatus.ACTIVE, LATER_EMAIL, LOWER_NAME);
        var first = save(tenant, UserStatus.ACTIVE, FIRST_EMAIL, UPPER_NAME);
        var last = save(tenant, UserStatus.ACTIVE, THIRD_EMAIL, LAST_NAME);
        var ids = Set.of(later.getId(), first.getId(), last.getId());

        var included = inTenant(tenant, () -> accounts.findAccounts(ids, SORT_QUERY, true));
        var global = inTenant(tenant, () -> accounts.searchAccounts(Set.of(), SORT_QUERY));

        var expected = List.of(first.getId(), later.getId(), last.getId());
        assertEquals(expected, included.stream().map(account -> account.id()).toList());
        assertEquals(expected, global.stream().map(account -> account.id()).toList());
    }

    @Test
    void testWhenMatchesExceedLimit_thenReturnFirstTwentyAfterSortingOnBothSearchPaths() {
        var tenant = UUID.randomUUID();
        var orderedIds = new ArrayList<UUID>();
        for (var index = FIRST_INDEX; index < EXCESS_RESULTS; index++) {
            orderedIds.add(save(tenant, UserStatus.ACTIVE, INDEXED_EMAIL.formatted(index), INDEXED_NAME.formatted(index)).getId());
        }
        var ids = Set.copyOf(orderedIds);

        var included = inTenant(tenant, () -> accounts.findAccounts(ids, QUERY, true));
        var global = inTenant(tenant, () -> accounts.searchAccounts(Set.of(), QUERY));

        var expected = orderedIds.subList(FIRST_INDEX, RESULT_LIMIT);
        assertEquals(expected, included.stream().map(account -> account.id()).toList());
        assertEquals(expected, global.stream().map(account -> account.id()).toList());
    }

    @Test
    void testWhenFirstTwentyMatchesExcluded_thenApplyExclusionBeforeLimit() {
        var tenant = UUID.randomUUID();
        var excluded = new HashSet<UUID>();
        for (var index = FIRST_INDEX; index < RESULT_LIMIT; index++) {
            excluded.add(save(tenant, UserStatus.ACTIVE, EARLY_EXCLUDED_EMAIL.formatted(index),
                    EARLY_EXCLUDED_NAME.formatted(index)).getId());
        }
        var eligible = new ArrayList<UUID>();
        for (var index = FIRST_INDEX; index < ELIGIBLE_RESULTS; index++) {
            eligible.add(save(tenant, UserStatus.ACTIVE, INDEXED_EMAIL.formatted(index), LATE_ELIGIBLE_NAME.formatted(index)).getId());
        }

        var result = inTenant(tenant, () -> accounts.searchAccounts(excluded, QUERY));

        assertEquals(eligible, result.stream().map(account -> account.id()).toList());
    }

    @Test
    void testWhenQueryBlank_thenReturnNoCandidatesEvenWhenProfilesExist() {
        var tenant = UUID.randomUUID();
        var user = save(tenant, UserStatus.ACTIVE, EMAIL, DISPLAY_NAME);

        assertTrue(inTenant(tenant, () -> accounts.findAccounts(Set.of(user.getId()), BLANK_QUERY, true)).isEmpty());
        assertTrue(inTenant(tenant, () -> accounts.searchAccounts(Set.of(), EMPTY)).isEmpty());
    }

    @Test
    void testWhenControllerInvoked_thenBindConfiguredDashboardTenantBeforeServiceTransaction() {
        var dashboardTenant = UUID.randomUUID();
        var otherTenant = UUID.randomUUID();
        var dashboardAccount = save(dashboardTenant, UserStatus.ACTIVE, EMAIL, DISPLAY_NAME);
        var otherAccount = save(otherTenant, UserStatus.ACTIVE, EMAIL, DISPLAY_NAME);
        var controller = new InternalAccountDirectoryController(accounts, new DashboardAccountProperties(dashboardTenant),
                Mappers.getMapper(UserWebMapper.class));

        TenantContext.callWithTenant(otherTenant, () -> {
            var lookup = controller.findAccounts(new AccountLookupRequest(
                    Set.of(dashboardAccount.getId(), otherAccount.getId()), null, false));
            assertEquals(List.of(dashboardAccount.getId()), lookup.getBody().stream().map(account -> account.userId()).toList());
            assertEquals(otherTenant, TenantContext.currentTenantId());
            var search = controller.searchAccounts(new AccountSearchRequest(Set.of(), QUERY));
            assertEquals(List.of(dashboardAccount.getId()), search.getBody().stream().map(account -> account.userId()).toList());
            assertEquals(otherTenant, TenantContext.currentTenantId());
            return null;
        });
    }

    private User save(UUID tenant, UserStatus status, String email, String name) {
        return inTenant(tenant, () -> users.save(createAccount(null, status, email, name)));
    }

    private <T> T inTenant(UUID tenant, Supplier<T> action) {
        return TenantContext.callWithTenant(tenant,
                () -> new TransactionTemplate(transactionManager).execute(_ -> action.get()));
    }
}
