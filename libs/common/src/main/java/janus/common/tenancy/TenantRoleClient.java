package janus.common.tenancy;

import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.tenancy.dto.TenantRoleResponse;
import janus.common.tenancy.dto.TenantAccessResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Optional;
import java.util.UUID;

@RequiredArgsConstructor
public final class TenantRoleClient {

    private static final String PATH = "/internal/tenants/{tenantId}/members/{userId}/role";

    private final RestClient restClient;

    public boolean hasActiveMembership(UUID tenantId, UUID userId) {
        try {
            var response = restClient.get()
                    .uri(builder -> builder.path("/internal/tenants").queryParam("userId", userId).build())
                    .accept(MediaType.APPLICATION_JSON).retrieve().toEntity(TenantAccessResponse[].class);
            var body = response.getBody();
            if (response.getStatusCode() != HttpStatus.OK || body == null) {
                throw new InvalidServiceResponseException("Tenancy service did not return tenant memberships");
            }
            for (var membership : body) {
                if (membership == null || membership.tenantId() == null || membership.role() == null) {
                    throw new InvalidServiceResponseException("Tenancy service returned invalid tenant memberships");
                }
                if (tenantId.equals(membership.tenantId())) {
                    return true;
                }
            }
            return false;
        } catch (RestClientException _) {
            throw new InvalidServiceResponseException("Tenancy service could not verify tenant membership");
        }
    }

    public Optional<TenantRole> findActiveRole(UUID tenantId, UUID userId) {
        try {
            var response = restClient.get()
                    .uri(PATH, tenantId, userId)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .toEntity(TenantRoleResponse.class);
            var body = response.getBody();
            if (response.getStatusCode() != HttpStatus.OK || body == null || body.role() == null) {
                throw new InvalidServiceResponseException("Tenancy service did not return an active tenant role");
            }
            return Optional.of(body.role());
        } catch (HttpClientErrorException.NotFound _) {
            return Optional.empty();
        } catch (RestClientException _) {
            throw new InvalidServiceResponseException("Tenancy service could not resolve the tenant role");
        }
    }
}
