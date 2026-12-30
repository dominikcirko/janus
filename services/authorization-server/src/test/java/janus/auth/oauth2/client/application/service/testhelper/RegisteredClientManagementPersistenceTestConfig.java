package janus.auth.oauth2.client.application.service.testhelper;

import janus.TestcontainersConfiguration;
import janus.auth.oauth2.client.adapter.out.persistence.RegisteredClientRepositoryAdapter;
import janus.auth.oauth2.client.adapter.out.persistence.mapper.RegisteredClientPersistenceMapperImpl;
import janus.auth.oauth2.client.application.mapper.RegisteredClientMapperImpl;
import janus.auth.oauth2.client.application.service.RegisteredClientService;
import janus.common.config.persistence.JpaAuditingConfig;
import janus.common.config.security.PasswordEncodingConfig;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

@TestConfiguration(proxyBeanMethods = false)
@Import({RegisteredClientService.class, RegisteredClientRepositoryAdapter.class,
        RegisteredClientPersistenceMapperImpl.class, RegisteredClientMapperImpl.class,
        PasswordEncodingConfig.class, JpaAuditingConfig.class,
        ClientPersistenceTestConfig.class, TestcontainersConfiguration.class})
public class RegisteredClientManagementPersistenceTestConfig {
}
