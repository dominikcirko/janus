package janus.auth.registration.adapter.out.http;

import janus.auth.registration.adapter.out.http.dto.RegistrationRequest;
import janus.auth.registration.adapter.out.http.dto.RegistrationResponse;
import janus.auth.registration.application.port.out.UserRegistrar;
import janus.auth.registration.application.port.usecase.model.UserRegistrationInput;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.UUID;

@RequiredArgsConstructor
public final class IdentityServiceUserRegistrar implements UserRegistrar {

    private static final String PATH = "/internal/identity/register";

    private final RestClient restClient;

    @Override
    public UUID register(UUID tenantId, UserRegistrationInput input) {
        var request = new RegistrationRequest(tenantId, input.email(), input.password(),
                input.displayName(), input.givenName(), input.familyName(), input.pictureUri(), input.userMetadata());
        try {
            var response = restClient.post()
                    .uri(PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .toEntity(RegistrationResponse.class);
            var body = response.getBody();
            if (response.getStatusCode() != HttpStatus.CREATED || body == null || body.userId() == null) {
                throw new InvalidServiceResponseException("Identity service did not return a registered user ID");
            }
            return body.userId();
        } catch (HttpClientErrorException.Conflict ex) {
            throw new ResourceAlreadyExistsException("User", "email", input.email());
        } catch (HttpClientErrorException.BadRequest ex) {
            throw new InvalidRequestException("Invalid user registration details");
        } catch (RestClientException ex) {
            throw new InvalidServiceResponseException("Identity service could not register the user");
        }
    }
}
