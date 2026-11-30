package janus.identity.user.adapter.out.http;

import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.identity.user.adapter.out.http.dto.TenantRoleResponse;
import janus.identity.user.application.port.out.TenantRoleLookup;
import janus.identity.user.domain.type.TenantRole;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Optional;
import java.util.UUID;

@RequiredArgsConstructor
public final class TenancyServiceTenantRoleLookup implements TenantRoleLookup {

    private static final String PATH = "/internal/tenants/{tenantId}/members/{userId}/role";

    private final RestClient restClient;

    @Override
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
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        } catch (RestClientException ex) {
            throw new InvalidServiceResponseException("Tenancy service could not resolve the tenant role");
        }
    }
}
