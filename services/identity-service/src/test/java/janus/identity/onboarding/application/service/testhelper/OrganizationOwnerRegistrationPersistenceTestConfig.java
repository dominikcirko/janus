package janus.identity.onboarding.application.service.testhelper;

import janus.TestcontainersConfiguration;
import janus.common.config.persistence.JpaAuditingConfig;
import janus.common.config.security.PasswordEncodingConfig;
import janus.identity.onboarding.adapter.out.persistence.OrganizationOwnerRegistrationRepositoryAdapter;
import janus.identity.onboarding.adapter.out.persistence.mapper.OrganizationOwnerRegistrationPersistenceMapperImpl;
import janus.identity.onboarding.application.service.OrganizationOwnerRegistrationService;
import janus.identity.user.adapter.out.persistence.PasswordCredentialRepositoryAdapter;
import janus.identity.user.adapter.out.persistence.UserRepositoryAdapter;
import janus.identity.user.adapter.out.persistence.mapper.PasswordCredentialPersistenceMapperImpl;
import janus.identity.user.adapter.out.persistence.mapper.UserPersistenceMapperImpl;
import janus.identity.user.application.mapper.UserMapperImpl;
import janus.identity.user.application.service.PasswordCredentialService;
import janus.identity.user.application.service.UserRegistrationService;
import janus.identity.user.application.service.testhelper.UserPersistenceTestConfig;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

@TestConfiguration(proxyBeanMethods = false)
@Import({OrganizationOwnerRegistrationService.class, OrganizationOwnerRegistrationRepositoryAdapter.class,
        OrganizationOwnerRegistrationPersistenceMapperImpl.class, UserRegistrationService.class,
        PasswordCredentialService.class, UserRepositoryAdapter.class, PasswordCredentialRepositoryAdapter.class,
        UserPersistenceMapperImpl.class, PasswordCredentialPersistenceMapperImpl.class, UserMapperImpl.class,
        PasswordEncodingConfig.class, JpaAuditingConfig.class, UserPersistenceTestConfig.class,
        TestcontainersConfiguration.class})
public class OrganizationOwnerRegistrationPersistenceTestConfig {
}
