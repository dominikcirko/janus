package janus;

import janus.common.tenancy.TenantRole;
import janus.common.tenancy.dto.UserAuthorityResponse;
import janus.tenancy.TenancyServiceApplication;
import janus.tenancy.organization.adapter.out.persistence.JpaOrganizationMembershipRepository;
import janus.tenancy.organization.adapter.out.persistence.JpaOrganizationRepository;
import janus.tenancy.organization.adapter.out.persistence.entity.OrganizationEntity;
import janus.tenancy.organization.adapter.out.persistence.entity.OrganizationMembershipEntity;
import janus.tenancy.organization.domain.type.OrganizationRole;
import janus.tenancy.organization.domain.type.OrganizationStatus;
import janus.tenancy.tenant.adapter.in.web.InternalTenantIssuerController;
import janus.tenancy.tenant.adapter.in.web.InternalTenantMembershipController;
import janus.tenancy.tenant.adapter.in.web.TenantController;
import janus.tenancy.tenant.adapter.in.web.dto.TenantIssuerResponse;
import janus.tenancy.tenant.adapter.out.persistence.JpaTenantMembershipRepository;
import janus.tenancy.tenant.adapter.out.persistence.JpaTenantRepository;
import janus.tenancy.tenant.adapter.out.persistence.entity.TenantEntity;
import janus.tenancy.tenant.adapter.out.persistence.entity.TenantMembershipEntity;
import janus.tenancy.tenant.domain.type.TenantEnvironment;
import janus.tenancy.tenant.domain.type.TenantStatus;
import janus.testhelper.TenancyApplicationTestConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(classes = TenancyServiceApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TenancyApplicationTestConfig.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Testcontainers
public class TenancyApplicationIntegrationTest {

    @Container
    private static final GenericContainer<?> REDIS = new GenericContainer<>(
            DockerImageName.parse(TenancyApplicationTestConfig.REDIS_IMAGE))
            .withExposedPorts(TenancyApplicationTestConfig.REDIS_PORT);

    private static final String LOOPBACK_BASE = "http://127.0.0.1:";
    private static final String ORGANIZATION_NAME = "Startup organization";
    private static final String TENANT_NAME = "Startup tenant";
    private static final String SLUG_PREFIX = "startup-";
    private static final String ISSUER = "https://tenancy.example/issuer";
    private static final String BEARER = "Bearer";
    private static final String API_VERSION = "1";
    private static final String ISSUER_SUFFIX = "/{tenantId}/issuer";
    private static final String AUTHORITY_SUFFIX = "/{tenantId}/members/{userId}/authority";
    private static final String TENANT_SUFFIX = "/tenants/{tenantId}";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

    @LocalServerPort
    private int port;
    @Autowired
    private JpaOrganizationRepository organizations;
    @Autowired
    private JpaOrganizationMembershipRepository organizationMembers;
    @Autowired
    private JpaTenantRepository tenants;
    @Autowired
    private JpaTenantMembershipRepository tenantMembers;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private HttpClient transport;
    private RestTestClient http;

    @DynamicPropertySource
    static void applicationProperties(DynamicPropertyRegistry registry) {
        TenancyApplicationTestConfig.registerProperties(registry, REDIS);
    }

    @BeforeEach
    void setUpClient() {
        transport = HttpClient.newBuilder().connectTimeout(REQUEST_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER).build();
        var factory = new JdkClientHttpRequestFactory(transport);
        factory.setReadTimeout(REQUEST_TIMEOUT);
        http = RestTestClient.bindToServer(factory).baseUrl(LOOPBACK_BASE + port).build();
    }

    @AfterEach
    void closeClient() {
        transport.close();
    }

    @Test
    void testWhenInternalServiceQueriesTenant_thenReturnStoredIssuerAndUserAuthority() {
        var userId = UUID.randomUUID();
        var tenantId = new TransactionTemplate(transactionManager).execute(_ -> {
            var organization = organizations.save(OrganizationEntity.builder().name(ORGANIZATION_NAME)
                    .slug(SLUG_PREFIX + UUID.randomUUID()).status(OrganizationStatus.ACTIVE).build());
            organizationMembers.save(OrganizationMembershipEntity.builder().organization(organization)
                    .userId(userId).role(OrganizationRole.OWNER).build());
            var tenant = tenants.save(TenantEntity.builder().organization(organization).name(TENANT_NAME)
                    .slug(SLUG_PREFIX + UUID.randomUUID()).environment(TenantEnvironment.DEVELOPMENT)
                    .status(TenantStatus.ACTIVE).issuer(ISSUER).build());
            tenantMembers.save(TenantMembershipEntity.builder().tenant(tenant)
                    .userId(userId).role(TenantRole.MEMBER).build());
            return tenant.getId();
        });

        var issuer = http.get().uri(InternalTenantIssuerController.PATH + ISSUER_SUFFIX, tenantId)
                .headers(headers -> headers.setBearerAuth(TenancyApplicationTestConfig.SERVICE_TOKEN))
                .exchange().expectStatus().isOk().expectBody(TenantIssuerResponse.class).returnResult().getResponseBody();
        var authority = http.get().uri(InternalTenantMembershipController.PATH + AUTHORITY_SUFFIX, tenantId, userId)
                .headers(headers -> headers.setBearerAuth(TenancyApplicationTestConfig.SERVICE_TOKEN))
                .exchange().expectStatus().isOk().expectBody(UserAuthorityResponse.class).returnResult().getResponseBody();

        assertNotNull(issuer);
        assertNotNull(authority);
        assertEquals(ISSUER, issuer.issuer());
        assertEquals(TenantRole.MEMBER, authority.tenantRole());
        assertTrue(authority.organizationAdministrator());
        assertFalse(authority.organizationCreator());
    }

    @Test
    void testWhenCredentialsMissing_thenProtectInternalAndBearerEndpoints() {
        var tenantId = UUID.randomUUID();
        http.get().uri(InternalTenantIssuerController.PATH + ISSUER_SUFFIX, tenantId).exchange()
                .expectStatus().isUnauthorized().expectHeader().valueEquals(HttpHeaders.WWW_AUTHENTICATE, BEARER)
                .expectBody().isEmpty();
        http.get().uri(TenantController.PATH.replace("{version}", API_VERSION) + TENANT_SUFFIX, tenantId)
                .exchange().expectStatus().isUnauthorized()
                .expectHeader().valueEquals(HttpHeaders.WWW_AUTHENTICATE, BEARER).expectBody();
    }
}
