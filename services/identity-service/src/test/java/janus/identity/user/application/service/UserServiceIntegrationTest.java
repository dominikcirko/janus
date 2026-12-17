package janus.identity.user.application.service;

import janus.TestcontainersConfiguration;
import janus.common.TenantContext;
import janus.common.config.persistence.JpaAuditingConfig;
import janus.common.config.security.PasswordEncodingConfig;
import janus.identity.user.adapter.out.persistence.JpaPasswordCredentialRepository;
import janus.identity.user.adapter.out.persistence.JpaUserRepository;
import janus.identity.user.adapter.out.persistence.PasswordCredentialRepositoryAdapter;
import janus.identity.user.adapter.out.persistence.UserRepositoryAdapter;
import janus.identity.user.adapter.out.persistence.mapper.PasswordCredentialPersistenceMapperImpl;
import janus.identity.user.adapter.out.persistence.mapper.UserPersistenceMapperImpl;
import janus.identity.user.application.mapper.UserMapperImpl;
import janus.identity.user.application.service.testhelper.UserPersistenceTestConfig;
import janus.identity.user.domain.type.UserStatus;
import janus.identity.user.testdata.UserTestDataFactory;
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

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(useDefaultFilters = false, bootstrapMode = BootstrapMode.LAZY)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Import({
        UserService.class,
        UserRegistrationService.class,
        PasswordCredentialService.class,
        UserRepositoryAdapter.class,
        PasswordCredentialRepositoryAdapter.class,
        UserPersistenceMapperImpl.class,
        PasswordCredentialPersistenceMapperImpl.class,
        UserMapperImpl.class,
        PasswordEncodingConfig.class,
        JpaAuditingConfig.class,
        UserPersistenceTestConfig.class,
        TestcontainersConfiguration.class
})
public class UserServiceIntegrationTest {

    private static final UUID TEST_TENANT_ID = UUID.fromString("1553b51f-5509-4eba-aed2-a2ede039bc4b");
    private static final String UNNORMALIZED_EMAIL = " User@Example.COM ";

    @Autowired
    private UserService userService;

    @Autowired
    private JpaUserRepository userRepository;

    @Autowired
    private JpaPasswordCredentialRepository passwordCredentialRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    void testWhenUserInputValid_thenPersistUserAndPasswordCredential() {
        var input = UserTestDataFactory.createInputWithEmail(UNNORMALIZED_EMAIL);

        TenantContext.callWithTenant(TEST_TENANT_ID, () -> {
            var transaction = new TransactionTemplate(transactionManager);
            var result = transaction.execute(_ -> userService.createUser(input));

            transaction.executeWithoutResult(_ -> {
                var persistedUser = userRepository.findById(result.id()).orElseThrow();
                var persistedCredential = passwordCredentialRepository.findById(result.id()).orElseThrow();

                assertEquals(TEST_TENANT_ID, persistedUser.getTenantId());
                assertEquals(UserTestDataFactory.TEST_EMAIL, persistedUser.getEmail());
                assertEquals(UserStatus.PENDING_ACTIVATION, persistedUser.getStatus());
                assertEquals(input.userMetadata(), persistedUser.getUserMetadata());
                assertTrue(passwordEncoder.matches(input.password(), persistedCredential.getPasswordHash()));
                assertFalse(persistedCredential.isMustChangePassword());
            });
            return null;
        });
    }
}
