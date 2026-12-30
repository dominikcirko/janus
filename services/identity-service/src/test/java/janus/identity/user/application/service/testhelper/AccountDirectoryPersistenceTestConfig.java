package janus.identity.user.application.service.testhelper;

import janus.TestcontainersConfiguration;
import janus.common.config.persistence.JpaAuditingConfig;
import janus.identity.user.adapter.out.persistence.UserRepositoryAdapter;
import janus.identity.user.adapter.out.persistence.mapper.UserPersistenceMapperImpl;
import janus.identity.user.application.mapper.UserMapperImpl;
import janus.identity.user.application.service.AccountDirectoryService;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

@TestConfiguration(proxyBeanMethods = false)
@Import({AccountDirectoryService.class, UserRepositoryAdapter.class, UserPersistenceMapperImpl.class,
        UserMapperImpl.class, JpaAuditingConfig.class, UserPersistenceTestConfig.class, TestcontainersConfiguration.class})
public class AccountDirectoryPersistenceTestConfig {
}
