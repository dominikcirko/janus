package janus.auth.config;

import janus.auth.dashboard.adapter.out.http.TenancyServiceDashboardTenantClient;
import janus.auth.dashboard.application.port.out.DashboardTenantLookup;
import janus.auth.oauth2.token.application.port.out.TenantAccessVerifier;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
public class DashboardConfig {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    private TenantAccessVerifier tenantAccessVerifier(DashboardTenantLookup tenants) {
        return (tenantId, userId) -> tenants.findByUserId(userId).stream()
                .anyMatch(tenant -> tenantId.equals(tenant.tenantId()));
    }

    @Bean(defaultCandidate = false)
    private HttpClient dashboardTenancyHttpClient() {
        return HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    @Bean
    private DashboardTenantLookup dashboardTenantLookup(
            @Qualifier("tenancyServiceRestClient") RestClient restClient,
            @Qualifier("dashboardTenancyHttpClient") HttpClient httpClient) {
        var factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(READ_TIMEOUT);
        return new TenancyServiceDashboardTenantClient(restClient.mutate().requestFactory(factory).build());
    }
}
