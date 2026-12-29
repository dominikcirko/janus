package janus.auth.config.testhelper;

import janus.auth.config.OrganizationOnboardingConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.web.client.RestClient;

@TestConfiguration(proxyBeanMethods = false)
@Import(OrganizationOnboardingConfig.class)
public class OrganizationOnboardingHttpClientTestConfig {

    public static final String TENANCY_TOKEN = "issuer-lookup-test-token";
    public static final String IDENTITY_TOKEN = "credential-lookup-test-token";

    @Bean
    private RestClient tenancyServiceRestClient(@Value("${test.tenancy-url}") String baseUrl) {
        return RestClient.builder().baseUrl(baseUrl)
                .defaultHeaders(headers -> headers.setBearerAuth(TENANCY_TOKEN)).build();
    }

    @Bean
    private RestClient identityServiceRestClient(@Value("${test.identity-url}") String baseUrl) {
        return RestClient.builder().baseUrl(baseUrl)
                .defaultHeaders(headers -> headers.setBearerAuth(IDENTITY_TOKEN)).build();
    }
}
