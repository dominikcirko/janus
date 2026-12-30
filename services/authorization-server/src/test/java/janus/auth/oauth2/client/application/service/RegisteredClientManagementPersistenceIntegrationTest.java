package janus.auth.oauth2.client.application.service;

import janus.auth.oauth2.client.adapter.out.persistence.JpaRegisteredClientRepository;
import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.application.service.testhelper.RegisteredClientManagementPersistenceTestConfig;
import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.client.domain.type.ClientStatus;
import janus.auth.oauth2.client.domain.type.ClientType;
import janus.auth.oauth2.common.type.GrantType;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.repository.config.BootstrapMode;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.CLIENT_NAME;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.OPENID;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.PROFILE;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.SCOPE;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.SECRET_EXPIRES_AT;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.UPDATED_CALLBACK;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.UPDATED_DESCRIPTION;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.UPDATED_NAME;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.UPDATED_URI;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.createClient;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.createMetadataUpdate;
import static janus.auth.oauth2.client.testdata.RegisteredClientManagementTestDataFactory.createUpdateWithoutOptionalMetadata;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(useDefaultFilters = false, bootstrapMode = BootstrapMode.LAZY)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import(RegisteredClientManagementPersistenceTestConfig.class)
public class RegisteredClientManagementPersistenceIntegrationTest {

    private static final String CLIENT_A_SUFFIX = "-client-a";
    private static final String CLIENT_B_SUFFIX = "-client-b";
    private static final String CLIENT_C_SUFFIX = "-client-c";
    private static final String FOREIGN_CLIENT_SUFFIX = "-foreign-client";
    private static final String MISSING_CLIENT_SUFFIX = "-missing-client";
    private static final String LAST_NAME = "Zulu";
    private static final String FIRST_NAME = "AAA foreign application";
    private static final String NAME_FIELD = "clientName";
    private static final String ID_FIELD = "clientId";
    private static final String TYPE_FIELD = "type";
    private static final String STATUS_FIELD = "status";
    private static final String SECRET_FIELD = "clientSecretHash";
    private static final String UNKNOWN_FIELD = "unknownField";
    private static final String ROLLBACK_MESSAGE = "Abort metadata change";
    private static final int FIRST_PAGE = 0;
    private static final int SECOND_PAGE = 1;
    private static final int OUT_OF_RANGE_PAGE = 5;
    private static final int ONE_CLIENT = 1;
    private static final int PAGE_LENGTH = 2;
    private static final long THREE_CLIENTS = 3L;
    private static final long NO_CLIENTS = 0L;
    private static final List<String> INVALID_SORT_FIELDS = List.of(SECRET_FIELD, UNKNOWN_FIELD);
    private static final List<String> ENUM_SORT_FIELDS = List.of(TYPE_FIELD, STATUS_FIELD);

    @Autowired
    private RegisteredClientService service;
    @Autowired
    private RegisteredClientRepository clients;
    @Autowired
    private JpaRegisteredClientRepository jpaClients;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private String clientA;
    private String clientB;
    private String clientC;
    private String foreignClient;
    private String missingClient;

    @BeforeEach
    void setUpClientIds() {
        var prefix = UUID.randomUUID().toString();
        clientA = prefix + CLIENT_A_SUFFIX;
        clientB = prefix + CLIENT_B_SUFFIX;
        clientC = prefix + CLIENT_C_SUFFIX;
        foreignClient = prefix + FOREIGN_CLIENT_SUFFIX;
        missingClient = prefix + MISSING_CLIENT_SUFFIX;
    }

    @AfterEach
    void verifyTenantReleased() {
        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenDefaultPagesContainDuplicateNames_thenUseClientIdTieBreakerAndExcludeOtherTenants() {
        var tenant = UUID.randomUUID();
        save(tenant, clientC, LAST_NAME);
        save(tenant, clientB, CLIENT_NAME);
        save(tenant, clientA, CLIENT_NAME);
        save(UUID.randomUUID(), foreignClient, FIRST_NAME);

        var first = inTenant(tenant, () -> service.getClients(PageRequest.of(FIRST_PAGE, ONE_CLIENT)));
        var second = inTenant(tenant, () -> service.getClients(PageRequest.of(SECOND_PAGE, ONE_CLIENT)));

        assertEquals(List.of(clientA), first.getContent().stream().map(client -> client.clientId()).toList());
        assertEquals(List.of(clientB), second.getContent().stream().map(client -> client.clientId()).toList());
        assertEquals(THREE_CLIENTS, first.getTotalElements());
        assertEquals(THREE_CLIENTS, second.getTotalElements());
        assertEquals(Sort.by(NAME_FIELD, ID_FIELD), first.getSort());
    }

    @Test
    void testWhenNameSortRequested_thenApplyDirectionAndStableIdTieBreaker() {
        var tenant = UUID.randomUUID();
        save(tenant, clientB, CLIENT_NAME);
        save(tenant, clientA, CLIENT_NAME);
        save(tenant, clientC, LAST_NAME);

        var result = inTenant(tenant,
                () -> service.getClients(PageRequest.of(FIRST_PAGE, PAGE_LENGTH, Sort.by(Sort.Order.desc(NAME_FIELD)))));

        assertEquals(List.of(clientC, clientA), result.getContent().stream().map(client -> client.clientId()).toList());
        assertEquals(Sort.by(Sort.Order.desc(NAME_FIELD), Sort.Order.asc(ID_FIELD)), result.getSort());
        assertEquals(THREE_CLIENTS, result.getTotalElements());
    }

    @Test
    void testWhenClientIdSortExplicit_thenPreserveRequestedDirection() {
        var tenant = UUID.randomUUID();
        save(tenant, clientA, CLIENT_NAME);
        save(tenant, clientB, CLIENT_NAME);
        var sort = Sort.by(Sort.Order.desc(ID_FIELD));

        var result = inTenant(tenant, () -> service.getClients(PageRequest.of(FIRST_PAGE, PAGE_LENGTH, sort)));

        assertEquals(List.of(clientB, clientA), result.getContent().stream().map(client -> client.clientId()).toList());
        assertEquals(sort, result.getSort());
    }

    @Test
    void testWhenPageEmptyOrBeyondLastPage_thenKeepTenantScopedTotal() {
        var tenant = UUID.randomUUID();
        save(UUID.randomUUID(), foreignClient, CLIENT_NAME);
        var empty = inTenant(tenant, () -> service.getClients(PageRequest.of(FIRST_PAGE, PAGE_LENGTH)));
        assertTrue(empty.isEmpty());
        assertEquals(NO_CLIENTS, empty.getTotalElements());
        save(tenant, clientA, CLIENT_NAME);

        var beyond = inTenant(tenant, () -> service.getClients(PageRequest.of(OUT_OF_RANGE_PAGE, PAGE_LENGTH)));

        assertTrue(beyond.isEmpty());
        assertEquals(ONE_CLIENT, beyond.getTotalElements());
        assertEquals(OUT_OF_RANGE_PAGE, beyond.getNumber());
    }

    @Test
    void testWhenOtherTenantUsesPublicClientId_thenRejectDetailAndUpdateAndPreserveOwnerData() {
        var owner = UUID.randomUUID();
        var other = UUID.randomUUID();
        var original = save(owner, clientA, CLIENT_NAME);

        assertThrows(ResourceNotFoundException.class, () -> inTenant(other, () -> service.getClient(clientA)));
        assertThrows(ResourceNotFoundException.class,
                () -> inTenant(other, () -> service.updateClient(clientA, createMetadataUpdate())));

        assertEquals(original, stored(owner, clientA));
        var detail = inTenant(owner, () -> service.getClient(clientA));
        assertEquals(clientA, detail.clientId());
        assertEquals(CLIENT_NAME, detail.clientName());
    }

    @Test
    void testWhenClientDoesNotExist_thenRejectDetailAndUpdateWithoutCreatingClient() {
        var tenant = UUID.randomUUID();

        assertThrows(ResourceNotFoundException.class, () -> inTenant(tenant, () -> service.getClient(missingClient)));
        assertThrows(ResourceNotFoundException.class,
                () -> inTenant(tenant, () -> service.updateClient(missingClient, createMetadataUpdate())));

        assertTrue(inTenant(tenant, () -> service.getClients(PageRequest.of(FIRST_PAGE, PAGE_LENGTH))).isEmpty());
    }

    @Test
    void testWhenMetadataUpdated_thenCommitAllEditableFieldsAndKeepCredentialsAndGrantConfiguration() {
        var tenant = UUID.randomUUID();
        var original = save(tenant, clientA, CLIENT_NAME);

        var result = inTenant(tenant, () -> service.updateClient(clientA, createMetadataUpdate()));
        var persisted = stored(tenant, clientA);

        assertEquals(UPDATED_NAME, persisted.getClientName());
        assertEquals(UPDATED_URI, persisted.getClientUri());
        assertEquals(UPDATED_DESCRIPTION, persisted.getDescription());
        assertEquals(Set.of(UPDATED_CALLBACK), persisted.getRedirectUris());
        assertEquals(Set.of(OPENID, PROFILE), persisted.getScopes());
        assertProtectedFieldsUnchanged(original, persisted);
        assertEquals(result, inTenant(tenant, () -> service.getClient(clientA)));
        assertEquals(SCOPE, result.scope());
    }

    @Test
    void testWhenOptionalMetadataCleared_thenRemovePreviousValuesAndScopeRows() {
        var tenant = UUID.randomUUID();
        var original = save(tenant, clientA, CLIENT_NAME);

        inTenant(tenant, () -> service.updateClient(clientA, createUpdateWithoutOptionalMetadata()));
        var persisted = stored(tenant, clientA);

        assertNull(persisted.getClientName());
        assertNull(persisted.getClientUri());
        assertNull(persisted.getDescription());
        assertTrue(persisted.getScopes().isEmpty());
        assertEquals(Set.of(UPDATED_CALLBACK), persisted.getRedirectUris());
        assertProtectedFieldsUnchanged(original, persisted);
    }

    @Test
    void testWhenRepositoryReceivesChangedProtectedFields_thenPersistOnlyEditableMetadata() {
        var tenant = UUID.randomUUID();
        var original = save(tenant, clientA, CLIENT_NAME);
        var replacement = RegisteredClient.builder()
                .id(UUID.randomUUID()).tenantId(UUID.randomUUID()).clientId(clientA)
                .clientIdIssuedAt(SECRET_EXPIRES_AT).type(ClientType.PUBLIC)
                .authenticationMethod(ClientAuthenticationMethod.NONE).status(ClientStatus.ACTIVE)
                .clientSecretHash(null).clientSecretExpiresAt(null)
                .grantTypes(Set.of(GrantType.CLIENT_CREDENTIALS)).responseTypes(Set.of())
                .clientName(UPDATED_NAME).clientUri(UPDATED_URI).description(UPDATED_DESCRIPTION)
                .redirectUris(Set.of(UPDATED_CALLBACK)).scopes(Set.of(PROFILE)).build();

        inTenant(tenant, () -> clients.updateMetadata(replacement));
        var persisted = stored(tenant, clientA);

        assertProtectedFieldsUnchanged(original, persisted);
        assertEquals(UPDATED_NAME, persisted.getClientName());
        assertEquals(Set.of(UPDATED_CALLBACK), persisted.getRedirectUris());
        assertEquals(Set.of(PROFILE), persisted.getScopes());
    }

    @Test
    void testWhenUpdateTransactionRollsBack_thenRestoreMetadataAndCollectionsAndAllowRetry() {
        var tenant = UUID.randomUUID();
        var original = save(tenant, clientA, CLIENT_NAME);
        var failure = new InvalidRequestException(ROLLBACK_MESSAGE);

        var thrown = assertThrows(InvalidRequestException.class, () -> inTenant(tenant, () -> {
            service.updateClient(clientA, createMetadataUpdate());
            jpaClients.flush();
            throw failure;
        }));

        assertSame(failure, thrown);
        assertEquals(original, stored(tenant, clientA));
        inTenant(tenant, () -> service.updateClient(clientA, createMetadataUpdate()));
        assertEquals(UPDATED_NAME, stored(tenant, clientA).getClientName());
    }

    @ParameterizedTest
    @FieldSource("INVALID_SORT_FIELDS")
    void testWhenSortFieldUnsupported_thenRejectPage(String field) {
        var tenant = UUID.randomUUID();

        assertThrows(InvalidRequestException.class,
                () -> inTenant(tenant, () -> service.getClients(PageRequest.of(FIRST_PAGE, PAGE_LENGTH, Sort.by(field)))));
    }

    @ParameterizedTest
    @FieldSource("ENUM_SORT_FIELDS")
    void testWhenCaseInsensitiveSortRequestedForEnum_thenRejectPage(String field) {
        var sort = Sort.by(Sort.Order.asc(field).ignoreCase());

        assertThrows(InvalidRequestException.class, () -> inTenant(UUID.randomUUID(),
                () -> service.getClients(PageRequest.of(FIRST_PAGE, PAGE_LENGTH, sort))));
    }

    @Test
    void testWhenOffsetExceedsJpaRange_thenRejectPage() {
        assertThrows(InvalidRequestException.class, () -> inTenant(UUID.randomUUID(),
                () -> service.getClients(PageRequest.of(Integer.MAX_VALUE, PAGE_LENGTH))));
    }

    private RegisteredClient save(UUID tenant, String clientId, String name) {
        inTenant(tenant, () -> clients.save(createClient(null, tenant, clientId, name)));
        return stored(tenant, clientId);
    }

    private RegisteredClient stored(UUID tenant, String clientId) {
        return inTenant(tenant, () -> clients.findByClientId(clientId).orElseThrow());
    }

    private <T> T inTenant(UUID tenant, Supplier<T> action) {
        return TenantContext.callWithTenant(tenant,
                () -> new TransactionTemplate(transactionManager).execute(_ -> action.get()));
    }

    private void assertProtectedFieldsUnchanged(RegisteredClient original, RegisteredClient persisted) {
        assertEquals(original.getId(), persisted.getId());
        assertEquals(original.getTenantId(), persisted.getTenantId());
        assertEquals(original.getClientId(), persisted.getClientId());
        assertEquals(original.getClientIdIssuedAt(), persisted.getClientIdIssuedAt());
        assertEquals(original.getClientSecretHash(), persisted.getClientSecretHash());
        assertEquals(original.getClientSecretExpiresAt(), persisted.getClientSecretExpiresAt());
        assertEquals(original.getType(), persisted.getType());
        assertEquals(original.getAuthenticationMethod(), persisted.getAuthenticationMethod());
        assertEquals(original.getStatus(), persisted.getStatus());
        assertEquals(original.getGrantTypes(), persisted.getGrantTypes());
        assertEquals(original.getResponseTypes(), persisted.getResponseTypes());
    }
}
