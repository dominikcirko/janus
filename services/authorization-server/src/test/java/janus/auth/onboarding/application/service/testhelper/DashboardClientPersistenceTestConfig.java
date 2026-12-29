package janus.auth.onboarding.application.service.testhelper;

import janus.TestcontainersConfiguration;
import janus.auth.oauth2.client.adapter.out.persistence.RegisteredClientRepositoryAdapter;
import janus.auth.oauth2.client.adapter.out.persistence.mapper.RegisteredClientPersistenceMapperImpl;
import janus.auth.oauth2.client.application.service.testhelper.ClientPersistenceTestConfig;
import janus.auth.onboarding.application.service.DashboardClientRegistrationService;
import janus.auth.properties.OrganizationOnboardingProperties;
import janus.common.config.persistence.JpaAuditingConfig;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.net.URI;

@TestConfiguration(proxyBeanMethods = false)
@Import({DashboardClientRegistrationService.class, RegisteredClientRepositoryAdapter.class,
        RegisteredClientPersistenceMapperImpl.class, JpaAuditingConfig.class,
        ClientPersistenceTestConfig.class, TestcontainersConfiguration.class})
public class DashboardClientPersistenceTestConfig {

    public static final String DASHBOARD_CALLBACK = "https://dashboard.example.test/auth/callback";
    private static final String ISSUER_BASE = "https://janus.example.test";
    private static final String ENVIRONMENT = "DEVELOPMENT";

    @Bean
    private OrganizationOnboardingProperties organizationOnboardingProperties() {
        return new OrganizationOnboardingProperties(URI.create(ISSUER_BASE), URI.create(DASHBOARD_CALLBACK), ENVIRONMENT);
    }
}
