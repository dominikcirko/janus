package janus.auth.config;

import janus.auth.oauth2.authorization.adapter.out.http.IdentityServiceCredentialVerifier;
import janus.auth.oauth2.authorization.application.port.out.UserCredentialVerifier;
import janus.auth.registration.adapter.out.http.IdentityServiceUserRegistrar;
import janus.auth.registration.application.port.out.UserRegistrar;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
public class IdentityServiceClientConfig {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    @Bean
    private UserCredentialVerifier userCredentialVerifier(
            @Qualifier("identityServiceRestClient") RestClient restClient) {
        return new IdentityServiceCredentialVerifier(restClient);
    }

    @Bean
    private UserRegistrar userRegistrar(@Qualifier("identityServiceRestClient") RestClient restClient) {
        return new IdentityServiceUserRegistrar(restClient);
    }

    @Bean
    private RestClient identityServiceRestClient(
            RestClient.Builder builder,
            @Value("${janus.security.identity-service-url}") String identityServiceUrl,
            @Value("${janus.security.credential-verification-service-token}") String serviceToken
    ) {
        if (identityServiceUrl.isBlank() || serviceToken.isBlank()) {
            throw new InvalidConfigurationException(
                    "Identity service calls require an identity-service URL and service token"
            );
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
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(READ_TIMEOUT);

        return builder.baseUrl(baseUri.toString())
                .requestFactory(requestFactory)
                .defaultHeaders(headers -> headers.setBearerAuth(serviceToken.strip()))
                .build();
    }
}
