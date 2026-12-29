package janus.identity.onboarding.application.service;

import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import janus.identity.onboarding.application.port.out.OrganizationOwnerRegistrationRepository;
import janus.identity.onboarding.application.port.usecase.OrganizationOwnerRegistrationUseCase;
import janus.identity.onboarding.application.port.usecase.model.OrganizationOwnerRegistrationInput;
import janus.identity.onboarding.application.service.testhelper.OrganizationOwnerRegistrationPersistenceTestConfig;
import janus.identity.user.application.port.usecase.PasswordCredentialUseCase;
import janus.identity.user.application.port.usecase.UserRegistrationUseCase;
import janus.identity.user.application.port.usecase.model.UserCreateInput;
import janus.identity.user.domain.type.UserStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.repository.config.BootstrapMode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(useDefaultFilters = false, bootstrapMode = BootstrapMode.LAZY)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import(OrganizationOwnerRegistrationPersistenceTestConfig.class)
public class OrganizationOwnerRegistrationIntegrationTest {

    private static final String EMAIL = "owner@example.test";
    private static final String OTHER_EMAIL = "other-owner@example.test";
    private static final String UNNORMALIZED_EMAIL = " Owner@Example.Test ";
    private static final String PASSWORD = "original-owner-password";
    private static final String DIFFERENT_PASSWORD = "different-owner-password";
    private static final String DISPLAY_NAME = "Owner";
    private static final String OTHER_DISPLAY_NAME = "Different owner";
    private static final String ID = "id";
    private static final String TENANT = "tenant";
    private static final long NO_ROWS = 0L;
    private static final long ONE_ROW = 1L;
    private static final String PASSWORD_HASH = "SELECT password_hash FROM user_password WHERE id = :id";
    private static final String USER_STATUS = "SELECT status FROM users WHERE id = :id";
    private static final String OWNER_COUNT = "SELECT count(*) FROM users WHERE tenant_id = :tenant";
    private static final String REGISTRATION_COUNT =
            "SELECT count(*) FROM organization_owner_registration WHERE tenant_id = :tenant";
    private static final String PASSWORD_COUNT = """
            SELECT count(*) FROM user_password p JOIN users u ON u.id = p.id WHERE u.tenant_id = :tenant
            """;
    private static final String REJECT_REQUEST = """
            ALTER TABLE organization_owner_registration ADD CONSTRAINT ck_test_owner_request
            CHECK (id <> '%s'::uuid)
            """;
    private static final String ALLOW_REQUEST =
            "ALTER TABLE organization_owner_registration DROP CONSTRAINT ck_test_owner_request";

    @Autowired
    private OrganizationOwnerRegistrationUseCase owners;
    @Autowired
    private OrganizationOwnerRegistrationRepository registrations;
    @Autowired
    private UserRegistrationUseCase ordinaryRegistration;
    @Autowired
    private PasswordCredentialUseCase passwords;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private TransactionTemplate transactions;
    @Autowired
    private JdbcClient jdbc;

    @AfterEach
    void verifyTenantReleased() {
        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenOwnerRegisters_thenCommitAnActiveTenantAccountThatCanAuthenticate() {
        var tenantId = UUID.randomUUID();
        var input = new OrganizationOwnerRegistrationInput(UUID.randomUUID(), UNNORMALIZED_EMAIL, PASSWORD, DISPLAY_NAME);

        var result = TenantContext.callWithTenant(tenantId, () -> owners.registerOwner(input));

        assertEquals(EMAIL, result.email());
        assertEquals(UserStatus.ACTIVE.name(), jdbc.sql(USER_STATUS).param(ID, result.userId()).query(String.class).single());
        assertEquals(tenantId, jdbc.sql("SELECT tenant_id FROM users WHERE id = :id")
                .param(ID, result.userId()).query(UUID.class).single());
        assertFalse(jdbc.sql("SELECT email_verified FROM users WHERE id = :id")
                .param(ID, result.userId()).query(Boolean.class).single());
        var hash = jdbc.sql(PASSWORD_HASH).param(ID, result.userId()).query(String.class).single();
        assertNotEquals(PASSWORD, hash);
        assertTrue(passwordEncoder.matches(PASSWORD, hash));
        assertCounts(tenantId, ONE_ROW);
        TenantContext.callWithTenant(tenantId, () -> {
            assertEquals(result.userId(), passwords.authenticate(EMAIL, PASSWORD).orElseThrow());
            assertTrue(passwords.authenticate(EMAIL, DIFFERENT_PASSWORD).isEmpty());
            return null;
        });
    }

    @Test
    void testWhenRegistrationIsRetriedWithAnotherPassword_thenKeepOriginalAccountAndPassword() {
        var tenantId = UUID.randomUUID();
        var requestId = UUID.randomUUID();
        var input = new OrganizationOwnerRegistrationInput(requestId, EMAIL, PASSWORD, DISPLAY_NAME);
        var first = TenantContext.callWithTenant(tenantId, () -> owners.registerOwner(input));
        var originalHash = jdbc.sql(PASSWORD_HASH).param(ID, first.userId()).query(String.class).single();
        var retry = new OrganizationOwnerRegistrationInput(requestId, EMAIL, DIFFERENT_PASSWORD, DISPLAY_NAME);

        var replay = TenantContext.callWithTenant(tenantId, () -> owners.registerOwner(retry));

        assertEquals(first, replay);
        assertCounts(tenantId, ONE_ROW);
        assertEquals(originalHash, jdbc.sql(PASSWORD_HASH).param(ID, first.userId()).query(String.class).single());
        TenantContext.callWithTenant(tenantId, () -> {
            assertEquals(first.userId(), passwords.authenticate(EMAIL, PASSWORD).orElseThrow());
            assertTrue(passwords.authenticate(EMAIL, DIFFERENT_PASSWORD).isEmpty());
            return null;
        });
    }

    @Test
    void testWhenRequestDetailsChange_thenRejectWithoutChangingTheOriginalAccount() {
        var tenantId = UUID.randomUUID();
        var requestId = UUID.randomUUID();
        var input = new OrganizationOwnerRegistrationInput(requestId, EMAIL, PASSWORD, DISPLAY_NAME);
        var original = TenantContext.callWithTenant(tenantId, () -> owners.registerOwner(input));
        var changedEmail = new OrganizationOwnerRegistrationInput(requestId, OTHER_EMAIL, PASSWORD, DISPLAY_NAME);
        var changedName = new OrganizationOwnerRegistrationInput(requestId, EMAIL, PASSWORD, OTHER_DISPLAY_NAME);

        TenantContext.callWithTenant(tenantId, () -> {
            assertThrows(InvalidRequestException.class, () -> owners.registerOwner(changedEmail));
            assertThrows(InvalidRequestException.class, () -> owners.registerOwner(changedName));
            assertEquals(original, owners.registerOwner(input));
            return null;
        });
        assertCounts(tenantId, ONE_ROW);
        assertEquals(EMAIL, jdbc.sql("SELECT email FROM users WHERE id = :id")
                .param(ID, original.userId()).query(String.class).single());
        assertEquals(DISPLAY_NAME, jdbc.sql("SELECT display_name FROM users WHERE id = :id")
                .param(ID, original.userId()).query(String.class).single());
    }

    @Test
    void testWhenEmailAlreadyBelongsToOrdinaryUser_thenDoNotAdoptOrActivateThatAccount() {
        var tenantId = UUID.randomUUID();
        var userInput = new UserCreateInput(EMAIL, PASSWORD, DISPLAY_NAME, null, null, null, Map.of());
        var existing = TenantContext.callWithTenant(tenantId, () -> ordinaryRegistration.registerUser(userInput));
        var input = new OrganizationOwnerRegistrationInput(UUID.randomUUID(), EMAIL, DIFFERENT_PASSWORD, DISPLAY_NAME);

        TenantContext.callWithTenant(tenantId, () -> {
            assertThrows(ResourceAlreadyExistsException.class, () -> owners.registerOwner(input));
            return null;
        });

        assertEquals(UserStatus.PENDING_ACTIVATION.name(), jdbc.sql(USER_STATUS)
                .param(ID, existing.id()).query(String.class).single());
        assertTrue(passwordEncoder.matches(PASSWORD, jdbc.sql(PASSWORD_HASH)
                .param(ID, existing.id()).query(String.class).single()));
        assertEquals(ONE_ROW, jdbc.sql(OWNER_COUNT).param(TENANT, tenantId).query(Long.class).single());
        assertEquals(NO_ROWS, jdbc.sql(REGISTRATION_COUNT).param(TENANT, tenantId).query(Long.class).single());
    }

    @Test
    void testWhenProgressInsertFails_thenRollBackAccountAndPasswordAndAllowRetry() {
        var tenantId = UUID.randomUUID();
        var input = new OrganizationOwnerRegistrationInput(UUID.randomUUID(), EMAIL, PASSWORD, DISPLAY_NAME);
        jdbc.sql(REJECT_REQUEST.formatted(input.requestId())).update();
        try {
            TenantContext.callWithTenant(tenantId, () -> {
                assertThrows(DataIntegrityViolationException.class, () -> owners.registerOwner(input));
                return null;
            });
            assertCounts(tenantId, NO_ROWS);
        } finally {
            jdbc.sql(ALLOW_REQUEST).update();
        }

        var retried = TenantContext.callWithTenant(tenantId, () -> owners.registerOwner(input));

        assertCounts(tenantId, ONE_ROW);
        assertEquals(UserStatus.ACTIVE.name(), jdbc.sql(USER_STATUS).param(ID, retried.userId()).query(String.class).single());
    }

    @Test
    void testWhenOtherTenantUsesSameRequestId_thenDoNotExposeOrOverwriteTheFirstTenantAccount() {
        var firstTenant = UUID.randomUUID();
        var otherTenant = UUID.randomUUID();
        var requestId = UUID.randomUUID();
        var input = new OrganizationOwnerRegistrationInput(requestId, EMAIL, PASSWORD, DISPLAY_NAME);
        var first = TenantContext.callWithTenant(firstTenant, () -> owners.registerOwner(input));

        TenantContext.callWithTenant(otherTenant, () -> {
            assertTrue(transactions.execute(_ -> registrations.findById(requestId)).isEmpty());
            assertThrows(DataIntegrityViolationException.class, () -> owners.registerOwner(input));
            assertTrue(passwords.authenticate(EMAIL, PASSWORD).isEmpty());
            return null;
        });

        assertCounts(firstTenant, ONE_ROW);
        assertCounts(otherTenant, NO_ROWS);
        assertEquals(first, TenantContext.callWithTenant(firstTenant, () -> owners.registerOwner(input)));
    }

    @Test
    void testWhenTwoTenantsUseSameEmail_thenCreateIndependentAccountsAndCredentials() {
        var firstTenant = UUID.randomUUID();
        var otherTenant = UUID.randomUUID();
        var firstInput = new OrganizationOwnerRegistrationInput(UUID.randomUUID(), EMAIL, PASSWORD, DISPLAY_NAME);
        var otherInput = new OrganizationOwnerRegistrationInput(UUID.randomUUID(), EMAIL, DIFFERENT_PASSWORD, DISPLAY_NAME);

        var first = TenantContext.callWithTenant(firstTenant, () -> owners.registerOwner(firstInput));
        var other = TenantContext.callWithTenant(otherTenant, () -> owners.registerOwner(otherInput));

        assertNotEquals(first.userId(), other.userId());
        TenantContext.callWithTenant(otherTenant, () -> {
            assertEquals(other.userId(), passwords.authenticate(EMAIL, DIFFERENT_PASSWORD).orElseThrow());
            assertTrue(passwords.authenticate(EMAIL, PASSWORD).isEmpty());
            return null;
        });
        assertCounts(firstTenant, ONE_ROW);
        assertCounts(otherTenant, ONE_ROW);
    }

    private void assertCounts(UUID tenantId, long expected) {
        assertEquals(expected, jdbc.sql(OWNER_COUNT).param(TENANT, tenantId).query(Long.class).single());
        assertEquals(expected, jdbc.sql(PASSWORD_COUNT).param(TENANT, tenantId).query(Long.class).single());
        assertEquals(expected, jdbc.sql(REGISTRATION_COUNT).param(TENANT, tenantId).query(Long.class).single());
    }
}
