package janus.tenancy.onboarding.application.service;

import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.tenancy.onboarding.application.port.out.OrganizationOnboardingRepository;
import janus.tenancy.onboarding.application.port.usecase.OrganizationOnboardingUseCase;
import janus.tenancy.onboarding.application.port.usecase.model.OrganizationOnboarding;
import janus.tenancy.onboarding.application.port.usecase.model.OrganizationOnboardingInput;
import janus.tenancy.onboarding.application.service.testhelper.OrganizationOnboardingPersistenceTestConfig;
import janus.tenancy.organization.domain.type.OrganizationStatus;
import janus.tenancy.tenant.domain.type.TenantEnvironment;
import janus.tenancy.tenant.domain.type.TenantStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.URI;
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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DataJpaTest(useDefaultFilters = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import(OrganizationOnboardingPersistenceTestConfig.class)
public class OrganizationOnboardingConcurrencyIntegrationTest {

    private static final String ORGANIZATION_NAME = "Concurrent signup company";
    private static final String TENANT_NAME = "Initial tenant";
    private static final String TENANT_SLUG = "initial";
    private static final String OWNER_EMAIL = "owner@example.test";
    private static final String SLUG_PREFIX = "concurrent-signup-";
    private static final String ID = "id";
    private static final String SLUG = "slug";
    private static final URI ISSUER_BASE = URI.create("https://janus.example.test");
    private static final long ONE_ROW = 1L;
    private static final long TWO_BLOCKED_REQUESTS = 2L;
    private static final long TIMEOUT_SECONDS = 20L;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);
    private static final String LOCK_ORGANIZATIONS = "LOCK TABLE organization IN SHARE MODE";
    private static final String BLOCKED_REQUESTS = "SELECT count(DISTINCT pid) FROM pg_locks WHERE NOT granted";
    private static final String ORGANIZATION_COUNT = "SELECT count(*) FROM organization WHERE slug LIKE :slug";
    private static final String TENANT_COUNT = "SELECT count(*) FROM tenant WHERE organization_id = :id";
    private static final String REQUEST_COUNT = "SELECT count(*) FROM organization_onboarding WHERE id = :id";
    private static final String OWNER_COUNT = "SELECT count(*) FROM organization_membership WHERE organization_id = :id";
    private static final String MEMBER_COUNT = "SELECT count(*) FROM tenant_membership WHERE tenant_id = :id";
    private static final String SAVED_OWNER = "SELECT owner_id FROM organization_onboarding WHERE id = :id";

    @Autowired
    private OrganizationOnboardingUseCase onboarding;
    @Autowired
    private OrganizationOnboardingRepository registrations;
    @Autowired
    private TransactionTemplate transactions;
    @Autowired
    private JdbcClient jdbc;

    @Test
    void testWhenSameSignupBeginsConcurrently_thenBothRequestsReturnOneCommittedReservation() throws Exception {
        var input = input(UUID.randomUUID(), SLUG_PREFIX + UUID.randomUUID());

        var requests = contend(() -> jdbc.sql(LOCK_ORGANIZATIONS).update(),
                () -> onboarding.begin(input), () -> onboarding.begin(input));
        var first = requests.getFirst().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        var second = requests.getLast().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertEquals(first, second);
        assertEquals(input.requestId(), first.id());
        assertSingleReservation(first, input.organizationSlug());
        assertEquals(first.issuer(), jdbc.sql("SELECT issuer FROM tenant WHERE id = :id")
                .param(ID, first.tenantId()).query(String.class).single());
    }

    @Test
    void testWhenSameRequestIdHasDifferentCompanyDetails_thenRejectLoserAndRollBackItsResources() throws Exception {
        var requestId = UUID.randomUUID();
        var slugPrefix = SLUG_PREFIX + UUID.randomUUID();
        var firstInput = input(requestId, slugPrefix + "-first");
        var secondInput = input(requestId, slugPrefix + "-second");

        var requests = contend(() -> jdbc.sql(LOCK_ORGANIZATIONS).update(),
                () -> onboarding.begin(firstInput), () -> onboarding.begin(secondInput));
        var winner = assertOneSuccessfulRequest(requests, InvalidRequestException.class);

        assertSingleReservation(winner, slugPrefix + "%");
        assertEquals(winner.organizationSlug(), jdbc.sql("SELECT slug FROM organization WHERE id = :id")
                .param(ID, winner.organizationId()).query(String.class).single());
    }

    @Test
    void testWhenSameOwnerCompletesConcurrently_thenBothRequestsReturnOneSetOfMemberships() throws Exception {
        var input = input(UUID.randomUUID(), SLUG_PREFIX + UUID.randomUUID());
        var reservation = onboarding.begin(input);
        var requestId = reservation.id();
        var ownerId = UUID.randomUUID();

        var requests = contend(() -> registrations.findByIdForUpdate(requestId).orElseThrow(),
                () -> onboarding.complete(requestId, ownerId), () -> onboarding.complete(requestId, ownerId));
        var first = requests.getFirst().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        var second = requests.getLast().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);

        assertEquals(first, second);
        assertEquals(ownerId, first.ownerId());
        assertCompleted(first);
    }

    @Test
    void testWhenDifferentOwnersCompleteConcurrently_thenKeepOnlyTheWinningOwner() throws Exception {
        var reservation = onboarding.begin(input(UUID.randomUUID(), SLUG_PREFIX + UUID.randomUUID()));
        var requestId = reservation.id();
        var firstOwner = UUID.randomUUID();
        var secondOwner = UUID.randomUUID();

        var requests = contend(() -> registrations.findByIdForUpdate(requestId).orElseThrow(),
                () -> onboarding.complete(requestId, firstOwner), () -> onboarding.complete(requestId, secondOwner));
        var winner = assertOneSuccessfulRequest(requests, ForbiddenException.class);

        assertCompleted(winner);
        assertEquals(winner.ownerId(), jdbc.sql("SELECT user_id FROM organization_membership WHERE organization_id = :id")
                .param(ID, winner.organizationId()).query(UUID.class).single());
        assertEquals(winner.ownerId(), jdbc.sql("SELECT user_id FROM tenant_membership WHERE tenant_id = :id")
                .param(ID, winner.tenantId()).query(UUID.class).single());
    }

    private <T> List<CompletableFuture<T>> contend(Runnable lock, Supplier<T> first, Supplier<T> second) throws Exception {
        var requests = new ArrayList<CompletableFuture<T>>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                transactions.executeWithoutResult(_ -> {
                    lock.run();
                    requests.add(CompletableFuture.supplyAsync(first, executor));
                    requests.add(CompletableFuture.supplyAsync(second, executor));
                    await().pollInSameThread().atMost(LOCK_WAIT_TIMEOUT).untilAsserted(() -> assertEquals(TWO_BLOCKED_REQUESTS,
                            jdbc.sql(BLOCKED_REQUESTS).query(Long.class).single()));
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

    private OrganizationOnboarding assertOneSuccessfulRequest(List<CompletableFuture<OrganizationOnboarding>> requests,
                                                              Class<? extends Throwable> expectedFailure) throws Exception {
        var firstSucceeded = !requests.getFirst().isCompletedExceptionally();
        var successful = firstSucceeded ? requests.getFirst() : requests.getLast();
        var failed = firstSucceeded ? requests.getLast() : requests.getFirst();
        var result = successful.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        var failure = assertThrows(ExecutionException.class, () -> failed.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        assertInstanceOf(expectedFailure, failure.getCause());
        return result;
    }

    private OrganizationOnboardingInput input(UUID requestId, String organizationSlug) {
        return new OrganizationOnboardingInput(requestId, ORGANIZATION_NAME, organizationSlug, TENANT_NAME,
                TENANT_SLUG, TenantEnvironment.DEVELOPMENT, OWNER_EMAIL, ISSUER_BASE);
    }

    private void assertSingleReservation(OrganizationOnboarding registration, String slugPattern) {
        assertEquals(ONE_ROW, jdbc.sql(ORGANIZATION_COUNT).param(SLUG, slugPattern).query(Long.class).single());
        assertEquals(ONE_ROW, jdbc.sql(TENANT_COUNT).param(ID, registration.organizationId()).query(Long.class).single());
        assertEquals(ONE_ROW, jdbc.sql(REQUEST_COUNT).param(ID, registration.id()).query(Long.class).single());
    }

    private void assertCompleted(OrganizationOnboarding registration) {
        assertEquals(registration.ownerId(), jdbc.sql(SAVED_OWNER).param(ID, registration.id()).query(UUID.class).single());
        assertEquals(OrganizationStatus.ACTIVE.name(), jdbc.sql("SELECT status FROM organization WHERE id = :id")
                .param(ID, registration.organizationId()).query(String.class).single());
        assertEquals(TenantStatus.ACTIVE.name(), jdbc.sql("SELECT status FROM tenant WHERE id = :id")
                .param(ID, registration.tenantId()).query(String.class).single());
        assertEquals(ONE_ROW, jdbc.sql(OWNER_COUNT).param(ID, registration.organizationId()).query(Long.class).single());
        assertEquals(ONE_ROW, jdbc.sql(MEMBER_COUNT).param(ID, registration.tenantId()).query(Long.class).single());
    }
}
