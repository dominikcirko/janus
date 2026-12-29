package janus.auth.onboarding.application.service;

import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.client.domain.type.ClientType;
import janus.auth.oauth2.common.type.GrantType;
import janus.auth.oauth2.common.type.ResponseType;
import janus.auth.onboarding.application.service.testhelper.DashboardClientPersistenceTestConfig;
import janus.common.TenantContext;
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

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static janus.auth.onboarding.application.service.testhelper.DashboardClientPersistenceTestConfig.DASHBOARD_CALLBACK;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(useDefaultFilters = false, bootstrapMode = BootstrapMode.LAZY)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import(DashboardClientPersistenceTestConfig.class)
public class DashboardClientRegistrationConcurrencyIntegrationTest {

    private static final String CLIENT_ID = "clientId";
    private static final String TENANT = "tenant";
    private static final String ID = "id";
    private static final long NO_ROWS = 0L;
    private static final long ONE_ROW = 1L;
    private static final long TWO_GRANTS = 2L;
    private static final long TWO_BLOCKED_REQUESTS = 2L;
    private static final long TIMEOUT_SECONDS = 20L;
    private static final Duration LOCK_WAIT_TIMEOUT = Duration.ofSeconds(10);
    private static final String LOCK_CLIENTS = "LOCK TABLE registered_client IN SHARE MODE";
    private static final String BLOCKED_REQUESTS = "SELECT count(DISTINCT pid) FROM pg_locks WHERE NOT granted";
    private static final String CLIENT_COUNT = "SELECT count(*) FROM registered_client WHERE client_id = :clientId";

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
    void testWhenSameDashboardRegisteredConcurrently_thenKeepOneClientAndOneSetOfMetadata() throws Exception {
        var tenantId = UUID.randomUUID();
        var clientId = UUID.randomUUID();

        var requests = contend(tenantId, tenantId, clientId);
        requests.getFirst().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        requests.getLast().get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        var stored = client(tenantId, clientId);

        assertEquals(ONE_ROW, jdbc.sql(CLIENT_COUNT).param(CLIENT_ID, clientId.toString()).query(Long.class).single());
        assertEquals(tenantId, stored.getTenantId());
        assertEquals(ClientType.PUBLIC, stored.getType());
        assertEquals(ClientAuthenticationMethod.NONE, stored.getAuthenticationMethod());
        assertNull(stored.getClientSecretHash());
        assertTrue(stored.isActive());
        assertEquals(Set.of(DASHBOARD_CALLBACK), stored.getRedirectUris());
        assertEquals(Set.of(GrantType.AUTHORIZATION_CODE, GrantType.REFRESH_TOKEN), stored.getGrantTypes());
        assertEquals(Set.of(ResponseType.CODE), stored.getResponseTypes());
        assertEquals(ONE_ROW, jdbc.sql("SELECT count(*) FROM registered_client_redirect_uri WHERE registered_client_id = :id")
                .param(ID, stored.getId()).query(Long.class).single());
        assertEquals(TWO_GRANTS, jdbc.sql("SELECT count(*) FROM registered_client_grant_type WHERE registered_client_id = :id")
                .param(ID, stored.getId()).query(Long.class).single());

        register(tenantId, clientId);
        assertEquals(stored, client(tenantId, clientId));
    }

    @Test
    void testWhenDifferentTenantsClaimSameClientIdConcurrently_thenOnlyWinnerOwnsTheClient() throws Exception {
        var firstTenant = UUID.randomUUID();
        var secondTenant = UUID.randomUUID();
        var clientId = UUID.randomUUID();

        var requests = contend(firstTenant, secondTenant, clientId);
        var firstSucceeded = !requests.getFirst().isCompletedExceptionally();
        var successful = firstSucceeded ? requests.getFirst() : requests.getLast();
        var failed = firstSucceeded ? requests.getLast() : requests.getFirst();
        successful.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        var failure = assertThrows(ExecutionException.class, () -> failed.get(TIMEOUT_SECONDS, TimeUnit.SECONDS));
        assertInstanceOf(DataIntegrityViolationException.class, failure.getCause());
        var winningTenant = firstSucceeded ? firstTenant : secondTenant;
        var losingTenant = firstSucceeded ? secondTenant : firstTenant;

        assertEquals(winningTenant, client(winningTenant, clientId).getTenantId());
        assertEquals(ONE_ROW, jdbc.sql(CLIENT_COUNT).param(CLIENT_ID, clientId.toString()).query(Long.class).single());
        assertEquals(NO_ROWS, jdbc.sql("SELECT count(*) FROM registered_client WHERE tenant_id = :tenant")
                .param(TENANT, losingTenant).query(Long.class).single());
        TenantContext.callWithTenant(losingTenant, () -> {
            var clientKey = clientId.toString();
            assertTrue(transactions.execute(_ -> clients.findByClientId(clientKey)).isEmpty());
            return null;
        });
    }

    private List<CompletableFuture<Void>> contend(UUID firstTenant, UUID secondTenant, UUID clientId) throws Exception {
        var requests = new ArrayList<CompletableFuture<Void>>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                TenantContext.callWithTenant(firstTenant, () -> {
                    transactions.executeWithoutResult(_ -> {
                        jdbc.sql(LOCK_CLIENTS).update();
                        requests.add(CompletableFuture.runAsync(() -> register(firstTenant, clientId), executor));
                        requests.add(CompletableFuture.runAsync(() -> register(secondTenant, clientId), executor));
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
