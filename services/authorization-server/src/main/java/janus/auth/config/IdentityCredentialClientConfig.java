package janus.auth.config;

import janus.auth.oauth2.authorization.adapter.out.http.IdentityCredentialClient;
import janus.auth.oauth2.authorization.application.port.out.IdentityCredentialVerifier;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
public class IdentityCredentialClientConfig {

    @Bean
    private IdentityCredentialVerifier identityCredentialVerifier(
            RestClient.Builder builder,
            @Value("${janus.security.identity-service-url:}") String identityServiceUrl,
            @Value("${janus.security.credential-verification-service-token:}") String serviceToken
    ) {
        if (identityServiceUrl.isBlank() || serviceToken.isBlank()) {
            return (tenantId, email, password) -> {
                throw new InvalidConfigurationException(
                        "Credential verification requires an identity-service URL and service token"
                );
            };
        }

        URI baseUri;
        try {
            baseUri = URI.create(identityServiceUrl.strip());
        } catch (IllegalArgumentException ex) {
            throw new InvalidConfigurationException("Identity service URL must be a valid HTTP or HTTPS URL");
        }
        if (baseUri.getHost() == null || baseUri.getUserInfo() != null
                || baseUri.getRawQuery() != null || baseUri.getRawFragment() != null
                || !("http".equalsIgnoreCase(baseUri.getScheme()) || "https".equalsIgnoreCase(baseUri.getScheme()))) {
            throw new InvalidConfigurationException("Identity service URL must be a valid HTTP or HTTPS URL");
        }

        var httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(5));

        var restClient = builder.baseUrl(baseUri.toString())
                .requestFactory(requestFactory)
                .defaultHeaders(headers -> headers.setBearerAuth(serviceToken.strip()))
                .build();
        return new IdentityCredentialClient(restClient);
    }
}
