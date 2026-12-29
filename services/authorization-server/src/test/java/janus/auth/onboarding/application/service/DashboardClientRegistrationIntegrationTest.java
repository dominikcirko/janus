package janus.auth.onboarding.application.service;

import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.client.domain.type.ClientStatus;
import janus.auth.oauth2.client.domain.type.ClientType;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.common.type.ResponseType;
import janus.auth.onboarding.application.service.testhelper.DashboardClientPersistenceTestConfig;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.security.authorization.JanusApiScope;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.repository.config.BootstrapMode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Set;
import java.util.UUID;

import static janus.auth.onboarding.application.service.testhelper.DashboardClientPersistenceTestConfig.DASHBOARD_CALLBACK;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(useDefaultFilters = false, bootstrapMode = BootstrapMode.LAZY)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import(DashboardClientPersistenceTestConfig.class)
public class DashboardClientRegistrationIntegrationTest {

    private static final String OTHER_CALLBACK = "https://other.example.test/auth/callback";
    private static final String CLIENT_ID = "clientId";
    private static final String TENANT = "tenant";
    private static final String STATUS = "status";
    private static final long NO_ROWS = 0L;
    private static final long ONE_ROW = 1L;
    private static final String CLIENT_COUNT = "SELECT count(*) FROM registered_client WHERE tenant_id = :tenant";
    private static final String REJECT_CALLBACK = """
            ALTER TABLE registered_client_redirect_uri ADD CONSTRAINT ck_test_dashboard_callback
            CHECK (redirect_uri <> '%s') NOT VALID
            """;
    private static final String ALLOW_CALLBACK =
            "ALTER TABLE registered_client_redirect_uri DROP CONSTRAINT ck_test_dashboard_callback";

    @Autowired
    private DashboardClientRegistrationService dashboardClients;
    @Autowired
    private RegisteredClientRepository clients;
    @Autowired
    private TransactionTemplate transactions;
    @Autowired
    private JdbcClient jdbc;

    @AfterEach
    void verifyTenantReleased() {
        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenDashboardRegistered_thenCommitReservedPublicClientWithTrustedSettings() {
        var tenantId = UUID.randomUUID();
        var clientId = UUID.randomUUID();

        register(tenantId, clientId);
        var stored = client(tenantId, clientId);

        assertEquals(clientId.toString(), stored.getClientId());
        assertEquals(tenantId, stored.getTenantId());
        assertEquals(ClientType.PUBLIC, stored.getType());
        assertEquals(ClientAuthenticationMethod.NONE, stored.getAuthenticationMethod());
        assertEquals(ClientStatus.ACTIVE, stored.getStatus());
        assertNull(stored.getClientSecretHash());
        assertNull(stored.getClientSecretExpiresAt());
        assertNotNull(stored.getClientIdIssuedAt());
        assertEquals(Set.of(DASHBOARD_CALLBACK), stored.getRedirectUris());
        assertEquals(Set.of(GrantType.AUTHORIZATION_CODE, GrantType.REFRESH_TOKEN), stored.getGrantTypes());
        assertEquals(Set.of(ResponseType.CODE), stored.getResponseTypes());
        assertTrue(stored.getScopes().contains(JanusApiScope.CLIENTS_WRITE.value()));
        assertTrue(stored.getScopes().contains(JanusApiScope.ORGANIZATIONS_WRITE.value()));
        assertTrue(stored.getScopes().contains(JanusApiScope.LOGS_READ.value()));
        assertFalse(stored.getScopes().contains(JanusApiScope.ORGANIZATIONS_CREATE.value()));
        assertEquals(ONE_ROW, jdbc.sql(CLIENT_COUNT).param(TENANT, tenantId).query(Long.class).single());
    }

    @Test
    void testWhenRegistrationIsRetried_thenKeepSameClientRowAndIssueTime() {
        var tenantId = UUID.randomUUID();
        var clientId = UUID.randomUUID();
        register(tenantId, clientId);
        var first = client(tenantId, clientId);

        register(tenantId, clientId);
        var replay = client(tenantId, clientId);

        assertEquals(first, replay);
        assertEquals(first.getId(), replay.getId());
        assertEquals(first.getClientIdIssuedAt(), replay.getClientIdIssuedAt());
        assertEquals(ONE_ROW, jdbc.sql(CLIENT_COUNT).param(TENANT, tenantId).query(Long.class).single());
    }

    @Test
    void testWhenExistingClientWasDisabled_thenRejectReplayWithoutReactivatingIt() {
        var tenantId = UUID.randomUUID();
        var clientId = UUID.randomUUID();
        register(tenantId, clientId);
        jdbc.sql("UPDATE registered_client SET client_status = :status WHERE client_id = :clientId")
                .param(STATUS, ClientStatus.DISABLED.name()).param(CLIENT_ID, clientId.toString()).update();

        TenantContext.callWithTenant(tenantId, () -> {
            assertThrows(InvalidRequestException.class, () -> dashboardClients.register(clientId));
            return null;
        });

        assertEquals(ClientStatus.DISABLED, client(tenantId, clientId).getStatus());
        assertEquals(ONE_ROW, jdbc.sql(CLIENT_COUNT).param(TENANT, tenantId).query(Long.class).single());
    }

    @Test
    void testWhenExistingCallbackChanged_thenRejectReplayWithoutReplacingTheCallback() {
        var tenantId = UUID.randomUUID();
        var clientId = UUID.randomUUID();
        register(tenantId, clientId);
        jdbc.sql("""
                UPDATE registered_client_redirect_uri SET redirect_uri = :callback
                WHERE registered_client_id = (SELECT id FROM registered_client WHERE client_id = :clientId)
                """).param("callback", OTHER_CALLBACK).param(CLIENT_ID, clientId.toString()).update();

        TenantContext.callWithTenant(tenantId, () -> {
            assertThrows(InvalidRequestException.class, () -> dashboardClients.register(clientId));
            return null;
        });

        assertEquals(Set.of(OTHER_CALLBACK), client(tenantId, clientId).getRedirectUris());
        assertEquals(ONE_ROW, jdbc.sql(CLIENT_COUNT).param(TENANT, tenantId).query(Long.class).single());
    }

    @Test
    void testWhenRedirectInsertFails_thenRollBackEntireClientAndAllowRetry() {
        var tenantId = UUID.randomUUID();
        var clientId = UUID.randomUUID();
        jdbc.sql(REJECT_CALLBACK.formatted(DASHBOARD_CALLBACK)).update();
        try {
            TenantContext.callWithTenant(tenantId, () -> {
                assertThrows(DataIntegrityViolationException.class, () -> dashboardClients.register(clientId));
                return null;
            });

            assertEquals(NO_ROWS, jdbc.sql(CLIENT_COUNT).param(TENANT, tenantId).query(Long.class).single());
        } finally {
            jdbc.sql(ALLOW_CALLBACK).update();
        }

        register(tenantId, clientId);

        assertEquals(Set.of(DASHBOARD_CALLBACK), client(tenantId, clientId).getRedirectUris());
        assertEquals(ONE_ROW, jdbc.sql(CLIENT_COUNT).param(TENANT, tenantId).query(Long.class).single());
    }

    @Test
    void testWhenOtherTenantUsesSameClientId_thenRejectInsteadOfAdoptingAnotherTenantsClient() {
        var firstTenant = UUID.randomUUID();
        var otherTenant = UUID.randomUUID();
        var clientId = UUID.randomUUID();
        register(firstTenant, clientId);

        TenantContext.callWithTenant(otherTenant, () -> {
            var clientKey = clientId.toString();
            assertTrue(transactions.execute(_ -> clients.findByClientId(clientKey)).isEmpty());
            assertThrows(DataIntegrityViolationException.class, () -> dashboardClients.register(clientId));
            return null;
        });

        assertEquals(firstTenant, client(firstTenant, clientId).getTenantId());
        assertEquals(NO_ROWS, jdbc.sql(CLIENT_COUNT).param(TENANT, otherTenant).query(Long.class).single());
        assertEquals(ONE_ROW, jdbc.sql(CLIENT_COUNT).param(TENANT, firstTenant).query(Long.class).single());
    }

    private void register(UUID tenantId, UUID clientId) {
        TenantContext.callWithTenant(tenantId, () -> {
            dashboardClients.register(clientId);
            return null;
        });
    }

    private RegisteredClient client(UUID tenantId, UUID clientId) {
        var clientKey = clientId.toString();
        return TenantContext.callWithTenant(tenantId,
                () -> transactions.execute(_ -> clients.findByClientId(clientKey).orElseThrow()));
    }
}
