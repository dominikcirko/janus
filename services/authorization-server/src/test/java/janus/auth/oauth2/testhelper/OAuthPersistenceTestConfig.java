package janus.auth.oauth2.testhelper;

import janus.auth.oauth2.authorization.adapter.out.persistence.AuthorizationCodeRepositoryAdapter;
import janus.auth.oauth2.authorization.adapter.out.persistence.mapper.AuthorizationCodePersistenceMapperImpl;
import janus.auth.oauth2.cleanup.adapter.out.persistence.JdbcTokenCleanupRepository;
import janus.auth.oauth2.token.adapter.out.persistence.RefreshTokenRepositoryAdapter;
import janus.auth.oauth2.token.adapter.out.persistence.mapper.RefreshTokenPersistenceMapperImpl;
import janus.common.TenantIdentifierResolver;
import janus.common.config.persistence.JpaAuditingConfig;
import org.hibernate.cfg.MultiTenancySettings;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.boot.liquibase.autoconfigure.LiquibaseAutoConfiguration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
@ImportAutoConfiguration(LiquibaseAutoConfiguration.class)
@Import({JpaAuditingConfig.class, AuthorizationCodeRepositoryAdapter.class,
        AuthorizationCodePersistenceMapperImpl.class, RefreshTokenRepositoryAdapter.class,
        RefreshTokenPersistenceMapperImpl.class, JdbcTokenCleanupRepository.class})
public class OAuthPersistenceTestConfig {

    private static final String POSTGRES_IMAGE = "postgres:18.4-alpine";

    @Bean
    @ServiceConnection
    private PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse(POSTGRES_IMAGE));
    }

    @Bean
    private HibernatePropertiesCustomizer tenantHibernateProperties() {
        return properties -> properties.put(
                MultiTenancySettings.MULTI_TENANT_IDENTIFIER_RESOLVER, new TenantIdentifierResolver());
    }
}
