package janus.auth.onboarding.adapter.out.http;

import janus.auth.onboarding.adapter.out.http.dto.OrganizationOnboardingCompletionRequest;
import janus.auth.onboarding.adapter.out.http.dto.OrganizationOnboardingRequest;
import janus.auth.onboarding.adapter.out.http.dto.OrganizationOnboardingResponse;
import janus.auth.onboarding.application.port.out.OrganizationOnboardingClient;
import janus.auth.onboarding.application.port.usecase.model.OrganizationOnboarding;
import janus.auth.onboarding.application.port.usecase.model.OrganizationRegistrationInput;
import janus.auth.properties.OrganizationOnboardingProperties;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.exceptionhandler.exception.ResourceAlreadyExistsException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.UUID;

@RequiredArgsConstructor
public final class TenancyServiceOnboardingClient implements OrganizationOnboardingClient {

    private static final String PATH = "/internal/organizations/onboarding";

    private final RestClient restClient;
    private final OrganizationOnboardingProperties properties;

    @Override
    public OrganizationOnboarding begin(OrganizationRegistrationInput input) {
        var request = new OrganizationOnboardingRequest(input.requestId(), input.organizationName(),
                input.organizationSlug(), input.tenantName(), input.tenantSlug(), properties.tenantEnvironment(),
                input.email(), properties.issuerBaseUrl());
        try {
            var response = restClient.post().uri(PATH)
                    .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                    .body(request).retrieve().toEntity(OrganizationOnboardingResponse.class);
            return toOnboarding(response, input.requestId());
        } catch (HttpClientErrorException.Conflict _) {
            throw new ResourceAlreadyExistsException("Organization", "slug", input.organizationSlug());
        } catch (HttpClientErrorException.BadRequest _) {
            throw new InvalidRequestException("Invalid organization onboarding details");
        } catch (RestClientException _) {
            throw new InvalidServiceResponseException("Tenancy service could not begin organization onboarding");
        }
    }

    @Override
    public OrganizationOnboarding complete(UUID requestId, UUID ownerId) {
        try {
            var response = restClient.post().uri(PATH + "/{requestId}/complete", requestId)
                    .contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                    .body(new OrganizationOnboardingCompletionRequest(ownerId))
                    .retrieve().toEntity(OrganizationOnboardingResponse.class);
            return toOnboarding(response, requestId);
        } catch (RestClientException _) {
            throw new InvalidServiceResponseException("Tenancy service could not complete organization onboarding");
        }
    }

    private OrganizationOnboarding toOnboarding(ResponseEntity<OrganizationOnboardingResponse> response,
                                                 UUID requestId) {
        var body = response.getBody();
        if (response.getStatusCode() != HttpStatus.OK || body == null || !requestId.equals(body.id())
                || body.organizationId() == null || body.tenantId() == null || body.consoleClientId() == null
                || body.issuer() == null || body.issuer().isBlank()) {
            throw new InvalidServiceResponseException("Tenancy service returned incomplete onboarding details");
        }
        return new OrganizationOnboarding(body.id(), body.organizationId(), body.tenantId(),
                body.consoleClientId(), body.ownerId(), body.issuer());
    }
}
