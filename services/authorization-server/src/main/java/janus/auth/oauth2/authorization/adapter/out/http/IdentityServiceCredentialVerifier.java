package janus.auth.oauth2.authorization.adapter.out.http;

import janus.auth.oauth2.authorization.adapter.out.http.dto.CredentialRequest;
import janus.auth.oauth2.authorization.adapter.out.http.dto.CredentialResponse;
import janus.auth.oauth2.authorization.application.port.out.UserCredentialVerifier;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Optional;
import java.util.UUID;

@RequiredArgsConstructor
public final class IdentityServiceCredentialVerifier implements UserCredentialVerifier {

    private static final String PATH = "/internal/identity/authenticate";

    private final RestClient restClient;

    @Override
    public Optional<UUID> verify(UUID tenantId, String email, String password) {
        try {
            var response = restClient.post()
                    .uri(PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(new CredentialRequest(tenantId, email, password))
                    .retrieve()
                    .toEntity(CredentialResponse.class);
            var body = response.getBody();
            if (response.getStatusCode() != HttpStatus.OK || body == null || body.userId() == null) {
                throw new InvalidServiceResponseException("Identity service did not return a verified user ID");
            }
            return Optional.of(body.userId());
        } catch (HttpClientErrorException.Forbidden ex) {
            return Optional.empty();
        } catch (RestClientException ex) {
            throw new InvalidServiceResponseException("Identity service could not verify credentials");
        }
    }
}
