package janus.tenancy.onboarding.application.service;

import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import janus.common.tenancy.TenantRole;
import janus.tenancy.onboarding.application.port.usecase.OrganizationOnboardingUseCase;
import janus.tenancy.onboarding.application.port.usecase.model.OrganizationOnboarding;
import janus.tenancy.onboarding.application.port.usecase.model.OrganizationOnboardingInput;
import janus.tenancy.onboarding.application.service.testhelper.OrganizationOnboardingPersistenceTestConfig;
import janus.tenancy.organization.domain.type.OrganizationRole;
import janus.tenancy.organization.domain.type.OrganizationStatus;
import janus.tenancy.tenant.domain.type.TenantEnvironment;
import janus.tenancy.tenant.domain.type.TenantMembershipStatus;
import janus.tenancy.tenant.domain.type.TenantStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(useDefaultFilters = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import(OrganizationOnboardingPersistenceTestConfig.class)
public class OrganizationOnboardingIntegrationTest {

    private static final String ORGANIZATION_NAME = "Onboarding company";
    private static final String TENANT_NAME = "Initial tenant";
    private static final String TENANT_SLUG = "initial";
    private static final String OWNER_EMAIL = "owner@example.test";
    private static final String OTHER_ORGANIZATION_NAME = "Another company";
    private static final URI ISSUER_BASE = URI.create("https://janus.example.test");
    private static final String SLUG_PREFIX = "onboarding-";
    private static final String ID = "id";
    private static final String USER_ID = "userId";
    private static final String SLUG = "slug";
    private static final String STATUS = "status";
    private static final long NO_ROWS = 0L;
    private static final long ONE_ROW = 1L;
    private static final String ORGANIZATION_STATUS = "SELECT status FROM organization WHERE id = :id";
    private static final String TENANT_STATUS = "SELECT status FROM tenant WHERE id = :id";
    private static final String OWNER_COUNT = "SELECT count(*) FROM organization_membership WHERE organization_id = :id";
    private static final String MEMBER_COUNT = "SELECT count(*) FROM tenant_membership WHERE tenant_id = :id";
    private static final String REQUEST_COUNT = "SELECT count(*) FROM organization_onboarding WHERE id = :id";
    private static final String SAVED_OWNER = "SELECT owner_id FROM organization_onboarding WHERE id = :id";
    private static final String ORGANIZATION_COUNT = "SELECT count(*) FROM organization WHERE slug = :slug";
    private static final String REJECT_REQUEST = """
            ALTER TABLE organization_onboarding ADD CONSTRAINT ck_test_onboarding_request
            CHECK (id <> '%s'::uuid)
            """;
    private static final String ALLOW_REQUEST =
            "ALTER TABLE organization_onboarding DROP CONSTRAINT ck_test_onboarding_request";
    private static final String REJECT_MEMBERSHIP = """
            ALTER TABLE tenant_membership ADD CONSTRAINT ck_test_onboarding_owner
            CHECK (user_id <> '%s'::uuid)
            """;
    private static final String ALLOW_MEMBERSHIP =
            "ALTER TABLE tenant_membership DROP CONSTRAINT ck_test_onboarding_owner";

    @Autowired
    private OrganizationOnboardingUseCase onboarding;
    @Autowired
    private JdbcClient jdbc;

    @Test
    void testWhenSignupBeginsAndIsRetried_thenReuseCommittedPendingResourcesAndIssuer() {
        var input = input(UUID.randomUUID(), SLUG_PREFIX + UUID.randomUUID());

        var first = onboarding.begin(input);
        var replay = onboarding.begin(input);

        assertEquals(first, replay);
        assertEquals(input.requestId(), first.id());
        assertNotNull(first.consoleClientId());
        assertNull(first.ownerId());
        assertTrue(first.issuer().startsWith(ISSUER_BASE + "/tenants/"));
        assertStatus(first, OrganizationStatus.SUSPENDED, TenantStatus.SUSPENDED);
        assertEquals(ONE_ROW, jdbc.sql(REQUEST_COUNT).param(ID, first.id()).query(Long.class).single());
        assertEquals(ONE_ROW, jdbc.sql(ORGANIZATION_COUNT)
                .param(SLUG, input.organizationSlug()).query(Long.class).single());
        assertEquals(ONE_ROW, jdbc.sql("SELECT count(*) FROM tenant WHERE organization_id = :id")
                .param(ID, first.organizationId()).query(Long.class).single());
        assertMembershipCounts(first, NO_ROWS);
    }

    @Test
    void testWhenRequestIdReusedWithDifferentDetails_thenKeepOriginalReservation() {
        var input = input(UUID.randomUUID(), SLUG_PREFIX + UUID.randomUUID());
        var first = onboarding.begin(input);
        var changed = new OrganizationOnboardingInput(input.requestId(), OTHER_ORGANIZATION_NAME,
                input.organizationSlug(), input.tenantName(), input.tenantSlug(), input.environment(),
                input.ownerEmail(), input.issuerBaseUrl());

        assertThrows(InvalidRequestException.class, () -> onboarding.begin(changed));

        assertEquals(first, onboarding.begin(input));
        assertStatus(first, OrganizationStatus.SUSPENDED, TenantStatus.SUSPENDED);
    }

    @Test
    void testWhenAnotherSignupUsesOccupiedSlug_thenDoNotAdoptItsOrganization() {
        var input = input(UUID.randomUUID(), SLUG_PREFIX + UUID.randomUUID());
        var first = onboarding.begin(input);
        var other = input(UUID.randomUUID(), input.organizationSlug());

        assertThrows(ResourceAlreadyExistsException.class, () -> onboarding.begin(other));

        assertEquals(NO_ROWS, jdbc.sql(REQUEST_COUNT).param(ID, other.requestId()).query(Long.class).single());
        assertEquals(first, onboarding.begin(input));
    }

    @Test
    void testWhenSavingProgressFails_thenRollBackOrganizationAndTenant() {
        var input = input(UUID.randomUUID(), SLUG_PREFIX + UUID.randomUUID());
        jdbc.sql(REJECT_REQUEST.formatted(input.requestId())).update();
        try {
            assertThrows(DataIntegrityViolationException.class, () -> onboarding.begin(input));

            assertEquals(NO_ROWS, jdbc.sql(REQUEST_COUNT).param(ID, input.requestId()).query(Long.class).single());
            assertEquals(NO_ROWS, jdbc.sql(ORGANIZATION_COUNT)
                    .param(SLUG, input.organizationSlug()).query(Long.class).single());
            assertEquals(NO_ROWS, jdbc.sql("""
                    SELECT count(*) FROM tenant t JOIN organization o ON o.id = t.organization_id
                    WHERE o.slug = :slug
                    """).param(SLUG, input.organizationSlug()).query(Long.class).single());
        } finally {
            jdbc.sql(ALLOW_REQUEST).update();
        }
        var retried = onboarding.begin(input);
        assertStatus(retried, OrganizationStatus.SUSPENDED, TenantStatus.SUSPENDED);
    }

    @Test
    void testWhenCompletionIsRetried_thenActivateOnceAndKeepSameOwnerMemberships() {
        var reservation = onboarding.begin(input(UUID.randomUUID(), SLUG_PREFIX + UUID.randomUUID()));
        var ownerId = UUID.randomUUID();

        var completed = onboarding.complete(reservation.id(), ownerId);
        var replay = onboarding.complete(reservation.id(), ownerId);

        assertEquals(completed, replay);
        assertEquals(ownerId, completed.ownerId());
        assertStatus(completed, OrganizationStatus.ACTIVE, TenantStatus.ACTIVE);
        assertMembershipCounts(completed, ONE_ROW);
        assertEquals(OrganizationRole.OWNER.name(), jdbc.sql("""
                SELECT role FROM organization_membership WHERE organization_id = :id AND user_id = :userId
                """).param(ID, completed.organizationId()).param(USER_ID, ownerId).query(String.class).single());
        assertEquals(TenantRole.OWNER.name(), jdbc.sql("""
                SELECT role FROM tenant_membership WHERE tenant_id = :id AND user_id = :userId
                """).param(ID, completed.tenantId()).param(USER_ID, ownerId).query(String.class).single());
        assertEquals(TenantMembershipStatus.ACTIVE.name(), jdbc.sql("""
                SELECT status FROM tenant_membership WHERE tenant_id = :id AND user_id = :userId
                """).param(ID, completed.tenantId()).param(USER_ID, ownerId).query(String.class).single());

        var differentOwner = UUID.randomUUID();
        var requestId = reservation.id();
        assertThrows(ForbiddenException.class, () -> onboarding.complete(requestId, differentOwner));
        assertEquals(ownerId, jdbc.sql(SAVED_OWNER).param(ID, reservation.id()).query(UUID.class).single());
        assertMembershipCounts(completed, ONE_ROW);
    }

    @Test
    void testWhenTenantMembershipCannotBeStored_thenRollBackAllCompletionChanges() {
        var reservation = onboarding.begin(input(UUID.randomUUID(), SLUG_PREFIX + UUID.randomUUID()));
        var ownerId = UUID.randomUUID();
        var requestId = reservation.id();
        jdbc.sql(REJECT_MEMBERSHIP.formatted(ownerId)).update();
        try {
            assertThrows(DataIntegrityViolationException.class, () -> onboarding.complete(requestId, ownerId));

            assertStatus(reservation, OrganizationStatus.SUSPENDED, TenantStatus.SUSPENDED);
            assertMembershipCounts(reservation, NO_ROWS);
            assertTrue(jdbc.sql(SAVED_OWNER).param(ID, reservation.id()).query(UUID.class).optional().isEmpty());
        } finally {
            jdbc.sql(ALLOW_MEMBERSHIP).update();
        }
        var completed = onboarding.complete(reservation.id(), ownerId);
        assertEquals(ownerId, completed.ownerId());
        assertStatus(completed, OrganizationStatus.ACTIVE, TenantStatus.ACTIVE);
    }

    @Test
    void testWhenCompletedResourcesLaterSuspended_thenReplayDoesNotReactivateThem() {
        var reservation = onboarding.begin(input(UUID.randomUUID(), SLUG_PREFIX + UUID.randomUUID()));
        var ownerId = UUID.randomUUID();
        onboarding.complete(reservation.id(), ownerId);
        jdbc.sql("UPDATE organization SET status = :status WHERE id = :id")
                .param(STATUS, OrganizationStatus.SUSPENDED.name()).param(ID, reservation.organizationId()).update();
        jdbc.sql("UPDATE tenant SET status = :status WHERE id = :id")
                .param(STATUS, TenantStatus.SUSPENDED.name()).param(ID, reservation.tenantId()).update();

        var replay = onboarding.complete(reservation.id(), ownerId);

        assertEquals(ownerId, replay.ownerId());
        assertStatus(replay, OrganizationStatus.SUSPENDED, TenantStatus.SUSPENDED);
        assertMembershipCounts(replay, ONE_ROW);
    }

    private OrganizationOnboardingInput input(UUID requestId, String organizationSlug) {
        return new OrganizationOnboardingInput(requestId, ORGANIZATION_NAME, organizationSlug, TENANT_NAME,
                TENANT_SLUG, TenantEnvironment.DEVELOPMENT, OWNER_EMAIL, ISSUER_BASE);
    }

    private void assertStatus(OrganizationOnboarding registration, OrganizationStatus organization, TenantStatus tenant) {
        assertEquals(organization.name(), jdbc.sql(ORGANIZATION_STATUS)
                .param(ID, registration.organizationId()).query(String.class).single());
        assertEquals(tenant.name(), jdbc.sql(TENANT_STATUS)
                .param(ID, registration.tenantId()).query(String.class).single());
    }

    private void assertMembershipCounts(OrganizationOnboarding registration, long expected) {
        assertEquals(expected, jdbc.sql(OWNER_COUNT).param(ID, registration.organizationId()).query(Long.class).single());
        assertEquals(expected, jdbc.sql(MEMBER_COUNT).param(ID, registration.tenantId()).query(Long.class).single());
    }
}
