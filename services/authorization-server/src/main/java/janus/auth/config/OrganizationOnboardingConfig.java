package janus.auth.config;

import janus.auth.onboarding.adapter.out.http.IdentityServiceOrganizationOwnerRegistrar;
import janus.auth.onboarding.adapter.out.http.TenancyServiceOnboardingClient;
import janus.auth.onboarding.application.port.out.OrganizationOnboardingClient;
import janus.auth.onboarding.application.port.out.OrganizationOwnerRegistrar;
import janus.auth.properties.OrganizationOnboardingProperties;
import janus.auth.properties.DashboardLoginProperties;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({OrganizationOnboardingProperties.class, DashboardLoginProperties.class})
public class OrganizationOnboardingConfig {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(10);

    @Bean
    private HttpClient onboardingHttpClient() {
        return HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    @Bean
    private OrganizationOnboardingClient organizationOnboardingClient(
            @Qualifier("tenancyServiceRestClient") RestClient restClient,
            @Qualifier("onboardingHttpClient") HttpClient httpClient,
            @Value("${janus.security.organization-onboarding-service-token}") String serviceToken,
            OrganizationOnboardingProperties properties) {
        return new TenancyServiceOnboardingClient(
                onboardingClient(restClient, httpClient, serviceToken), properties);
    }

    @Bean
    private OrganizationOwnerRegistrar organizationOwnerRegistrar(
            @Qualifier("identityServiceRestClient") RestClient restClient,
            @Qualifier("onboardingHttpClient") HttpClient httpClient,
            @Value("${janus.security.organization-onboarding-service-token}") String serviceToken) {
        return new IdentityServiceOrganizationOwnerRegistrar(onboardingClient(restClient, httpClient, serviceToken));
    }

    private RestClient onboardingClient(RestClient client, HttpClient httpClient, String serviceToken) {
        if (serviceToken.isBlank()) {
            throw new InvalidConfigurationException(
                    "janus.security.organization-onboarding-service-token must not be blank");
        }
        var factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(READ_TIMEOUT);
        return client.mutate().requestFactory(factory)
                .defaultHeaders(headers -> headers.setBearerAuth(serviceToken.strip())).build();
    }
}
