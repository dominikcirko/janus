package janus.auth.onboarding.adapter.out.http;

import janus.auth.onboarding.adapter.out.http.dto.OrganizationOwnerRegistrationRequest;
import janus.auth.onboarding.adapter.out.http.dto.OrganizationOwnerRegistrationResponse;
import janus.auth.onboarding.application.port.out.OrganizationOwnerRegistrar;
import janus.auth.onboarding.application.port.usecase.model.OrganizationRegistrationInput;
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
public final class IdentityServiceOrganizationOwnerRegistrar implements OrganizationOwnerRegistrar {

    private static final String PATH = "/internal/identity/owners/register";

    private final RestClient restClient;

    @Override
    public UUID register(UUID tenantId, OrganizationRegistrationInput input) {
        var request = new OrganizationOwnerRegistrationRequest(input.requestId(), tenantId,
                input.email(), input.password(), input.displayName());
        try {
            var response = restClient.post().uri(PATH)
                    .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                    .body(request).retrieve().toEntity(OrganizationOwnerRegistrationResponse.class);
            var body = response.getBody();
            if (response.getStatusCode() != HttpStatus.OK || body == null || body.userId() == null) {
                throw new InvalidServiceResponseException("Identity service did not return an owner account ID");
            }
            return body.userId();
        } catch (HttpClientErrorException.Conflict _) {
            throw new ResourceAlreadyExistsException("User", "email", input.email());
        } catch (HttpClientErrorException.BadRequest _) {
            throw new InvalidRequestException("Invalid owner registration details");
        } catch (RestClientException _) {
            throw new InvalidServiceResponseException("Identity service could not register the owner");
        }
    }
}
