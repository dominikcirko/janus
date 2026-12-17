package janus.auth.oauth2.client.application.service;

import janus.TestcontainersConfiguration;
import janus.auth.oauth2.client.adapter.out.persistence.JpaRegisteredClientRepository;
import janus.auth.oauth2.client.adapter.out.persistence.RegisteredClientRepositoryAdapter;
import janus.auth.oauth2.client.adapter.out.persistence.mapper.RegisteredClientPersistenceMapperImpl;
import janus.auth.oauth2.client.application.mapper.RegisteredClientMapperImpl;
import janus.auth.oauth2.client.application.service.testhelper.ClientPersistenceTestConfig;
import janus.auth.oauth2.client.testdata.RegisteredClientTestDataFactory;
import janus.common.TenantContext;
import janus.common.config.persistence.JpaAuditingConfig;
import janus.common.config.security.PasswordEncodingConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.repository.config.BootstrapMode;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(useDefaultFilters = false, bootstrapMode = BootstrapMode.LAZY)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import({
        RegisteredClientService.class,
        RegisteredClientRepositoryAdapter.class,
        RegisteredClientPersistenceMapperImpl.class,
        RegisteredClientMapperImpl.class,
        PasswordEncodingConfig.class,
        JpaAuditingConfig.class,
        ClientPersistenceTestConfig.class,
        TestcontainersConfiguration.class
})
public class RegisteredClientServiceIntegrationTest {

    private static final UUID TEST_TENANT_ID = UUID.fromString("1553b51f-5509-4eba-aed2-a2ede039bc4b");
    private static final String OPENID_SCOPE = "openid";
    private static final String PROFILE_SCOPE = "profile";

    @Autowired
    private RegisteredClientService registeredClientService;

    @Autowired
    private JpaRegisteredClientRepository registeredClientRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void testWhenRegistrationValid_thenPersistClient() {
        var input = RegisteredClientTestDataFactory
                .createValidConfidentialAuthorizationCodeInput();

        TenantContext.callWithTenant(TEST_TENANT_ID, () -> {
            var transaction = new TransactionTemplate(transactionManager);
            var result = transaction.execute(_ -> registeredClientService.registerClient(input));

            transaction.executeWithoutResult(_ -> {
                var persistedClient = registeredClientRepository
                        .findByClientId(result.clientId())
                        .orElseThrow();

                assertEquals(TEST_TENANT_ID, persistedClient.getTenantId());
                assertEquals(input.clientName(), persistedClient.getClientName());
                assertEquals(input.redirectUris(), persistedClient.getRedirectUris());
                assertEquals(input.grantTypes(), persistedClient.getGrantTypes());
                assertEquals(input.responseTypes(), persistedClient.getResponseTypes());
                assertEquals(Set.of(OPENID_SCOPE, PROFILE_SCOPE), persistedClient.getScopes());
                assertTrue(passwordEncoder.matches(result.clientSecret(), persistedClient.getClientSecretHash()));
            });
            return null;
        });
    }
}
