package janus.identity.onboarding.application.service;

import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.identity.onboarding.application.port.usecase.OrganizationOwnerRegistrationUseCase;
import janus.identity.onboarding.application.port.usecase.model.OrganizationOwnerRegistration;
import janus.identity.onboarding.application.port.usecase.model.OrganizationOwnerRegistrationInput;
import janus.identity.onboarding.application.service.testhelper.OrganizationOwnerRegistrationPersistenceTestConfig;
import janus.identity.user.application.port.usecase.PasswordCredentialUseCase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.repository.config.BootstrapMode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(useDefaultFilters = false, bootstrapMode = BootstrapMode.LAZY)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import(OrganizationOwnerRegistrationPersistenceTestConfig.class)
public class OrganizationOwnerRegistrationConcurrencyIntegrationTest {

    private static final String EMAIL = "concurrent-owner@example.test";
    private static final String OTHER_EMAIL = "other-concurrent-owner@example.test";
    private static final String PASSWORD = "concurrent-owner-password";
    private static final String OTHER_PASSWORD = "another-owner-password";
    private static final String DISPLAY_NAME = "Owner";
    private static final String ID = "id";
    private static final String TENANT = "tenant";
    private static final long ONE_ROW = 1L;
    private static final long TWO_BLOCKED_REQUESTS = 2L;
    private static final long TIMEOUT_SECONDS = 20L;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);
    private static final String LOCK_USERS = "LOCK TABLE users IN SHARE MODE";
    private static final String BLOCKED_REQUESTS = "SELECT count(DISTINCT pid) FROM pg_locks WHERE NOT granted";
    private static final String PASSWORD_HASH = "SELECT password_hash FROM user_password WHERE id = :id";
    private static final String OWNER_COUNT = "SELECT count(*) FROM users WHERE tenant_id = :tenant";
    private static final String REGISTRATION_COUNT =
            "SELECT count(*) FROM organization_owner_registration WHERE tenant_id = :tenant";
    private static final String PASSWORD_COUNT = """
            SELECT count(*) FROM user_password p JOIN users u ON u.id = p.id WHERE u.tenant_id = :tenant
            """;

    @Autowired
    private OrganizationOwnerRegistrationUseCase owners;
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
    void testWhenSameOwnerRegistersConcurrently_thenReturnOneAccountAndKeepItsPasswordOnRetry() throws Exception {
        var tenantId = UUID.randomUUID();
        var requestId = UUID.randomUUID();
        var input = new OrganizationOwnerRegistrationInput(requestId, EMAIL, PASSWORD, DISPLAY_NAME);

        var requests = contend(tenantId, () -> register(tenantId, input), () -> register(tenantId, input));
        var first = requests.getFirst().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        var second = requests.getLast().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertEquals(first, second);
        assertCounts(tenantId);
        var originalHash = jdbc.sql(PASSWORD_HASH).param(ID, first.userId()).query(String.class).single();
        assertTrue(passwordEncoder.matches(PASSWORD, originalHash));
        var replay = new OrganizationOwnerRegistrationInput(requestId, EMAIL, OTHER_PASSWORD, DISPLAY_NAME);
        assertEquals(first, register(tenantId, replay));
        assertEquals(originalHash, jdbc.sql(PASSWORD_HASH).param(ID, first.userId()).query(String.class).single());
        TenantContext.callWithTenant(tenantId, () -> {
            assertEquals(first.userId(), passwords.authenticate(EMAIL, PASSWORD).orElseThrow());
            assertTrue(passwords.authenticate(EMAIL, OTHER_PASSWORD).isEmpty());
            return null;
        });
    }

    @Test
    void testWhenSameRequestIdHasDifferentEmails_thenRejectLoserWithoutLeavingAnotherAccount() throws Exception {
        var tenantId = UUID.randomUUID();
        var requestId = UUID.randomUUID();
        var firstInput = new OrganizationOwnerRegistrationInput(requestId, EMAIL, PASSWORD, DISPLAY_NAME);
        var secondInput = new OrganizationOwnerRegistrationInput(requestId, OTHER_EMAIL, PASSWORD, DISPLAY_NAME);

        var requests = contend(tenantId, () -> register(tenantId, firstInput), () -> register(tenantId, secondInput));
        var firstSucceeded = !requests.getFirst().isCompletedExceptionally();
        var successful = firstSucceeded ? requests.getFirst() : requests.getLast();
        var failed = firstSucceeded ? requests.getLast() : requests.getFirst();
        var winner = successful.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        var failure = assertThrows(ExecutionException.class, () -> failed.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));

        assertInstanceOf(InvalidRequestException.class, failure.getCause());
        assertCounts(tenantId);
        assertEquals(winner.email(), jdbc.sql("SELECT email FROM users WHERE id = :id")
                .param(ID, winner.userId()).query(String.class).single());
        var rejectedEmail = firstSucceeded ? OTHER_EMAIL : EMAIL;
        TenantContext.callWithTenant(tenantId, () -> {
            assertTrue(passwords.authenticate(rejectedEmail, PASSWORD).isEmpty());
            assertEquals(winner.userId(), passwords.authenticate(winner.email(), PASSWORD).orElseThrow());
            return null;
        });
    }

    @Test
    void testWhenSeparateTenantsRegisterSameEmailConcurrently_thenKeepBothAccountsAndPasswordsIsolated() throws Exception {
        var firstTenant = UUID.randomUUID();
        var secondTenant = UUID.randomUUID();
        var firstInput = new OrganizationOwnerRegistrationInput(UUID.randomUUID(), EMAIL, PASSWORD, DISPLAY_NAME);
        var secondInput = new OrganizationOwnerRegistrationInput(UUID.randomUUID(), EMAIL, OTHER_PASSWORD, DISPLAY_NAME);

        var requests = contend(firstTenant, () -> register(firstTenant, firstInput), () -> register(secondTenant, secondInput));
        var first = requests.getFirst().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        var second = requests.getLast().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertNotEquals(first.userId(), second.userId());
        assertCounts(firstTenant);
        assertCounts(secondTenant);
        TenantContext.callWithTenant(firstTenant, () -> {
            assertEquals(first.userId(), passwords.authenticate(EMAIL, PASSWORD).orElseThrow());
            assertTrue(passwords.authenticate(EMAIL, OTHER_PASSWORD).isEmpty());
            return null;
        });
        TenantContext.callWithTenant(secondTenant, () -> {
            assertEquals(second.userId(), passwords.authenticate(EMAIL, OTHER_PASSWORD).orElseThrow());
            assertTrue(passwords.authenticate(EMAIL, PASSWORD).isEmpty());
            return null;
        });
    }

    private List<CompletableFuture<OrganizationOwnerRegistration>> contend(UUID coordinatorTenant,
            Supplier<OrganizationOwnerRegistration> first, Supplier<OrganizationOwnerRegistration> second) throws Exception {
        var requests = new ArrayList<CompletableFuture<OrganizationOwnerRegistration>>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                TenantContext.callWithTenant(coordinatorTenant, () -> {
                    transactions.executeWithoutResult(_ -> {
                        jdbc.sql(LOCK_USERS).update();
                        requests.add(CompletableFuture.supplyAsync(first, executor));
                        requests.add(CompletableFuture.supplyAsync(second, executor));
                        await().pollInSameThread().atMost(LOCK_WAIT_TIMEOUT).untilAsserted(() -> assertEquals(TWO_BLOCKED_REQUESTS,
                                jdbc.sql(BLOCKED_REQUESTS).query(Long.class).single()));
                    });
                    return null;
                });
                CompletableFuture.allOf(requests.toArray(CompletableFuture<?>[]::new))
                        .handle((_, _) -> null).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
                return List.copyOf(requests);
            } finally {
                requests.forEach(request -> request.cancel(true));
                executor.shutdownNow();
            }
        }
    }

    private OrganizationOwnerRegistration register(UUID tenantId, OrganizationOwnerRegistrationInput input) {
        return TenantContext.callWithTenant(tenantId, () -> owners.registerOwner(input));
    }

    private void assertCounts(UUID tenantId) {
        assertEquals(ONE_ROW, jdbc.sql(OWNER_COUNT).param(TENANT, tenantId).query(Long.class).single());
        assertEquals(ONE_ROW, jdbc.sql(PASSWORD_COUNT).param(TENANT, tenantId).query(Long.class).single());
        assertEquals(ONE_ROW, jdbc.sql(REGISTRATION_COUNT).param(TENANT, tenantId).query(Long.class).single());
    }
}
