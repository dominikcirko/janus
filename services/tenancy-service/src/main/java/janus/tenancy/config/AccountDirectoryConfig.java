package janus.tenancy.config;

import janus.common.config.security.TokenVerifierProperties;
import janus.tenancy.properties.AccountDirectoryProperties;
import janus.tenancy.account.adapter.out.http.IdentityServiceMemberAccountClient;
import janus.tenancy.account.application.port.out.MemberAccountDirectory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AccountDirectoryProperties.class)
public class AccountDirectoryConfig {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    @Bean(defaultCandidate = false)
    private HttpClient accountDirectoryHttpClient() {
        return HttpClient.newBuilder().connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    @Bean
    private MemberAccountDirectory memberAccountDirectory(RestClient.Builder builder,
            AccountDirectoryProperties properties, TokenVerifierProperties security,
            @Qualifier("accountDirectoryHttpClient") HttpClient httpClient) {
        var factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(READ_TIMEOUT);
        var client = builder.clone().baseUrl(properties.serviceUrl().toString()).requestFactory(factory)
                .defaultHeaders(headers -> headers.setBearerAuth(security.tenantIssuerServiceToken())).build();
        return new IdentityServiceMemberAccountClient(client);
    }
}
