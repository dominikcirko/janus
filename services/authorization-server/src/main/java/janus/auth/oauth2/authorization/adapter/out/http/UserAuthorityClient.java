package janus.auth.oauth2.authorization.adapter.out.http;

import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.tenancy.UserAuthority;
import janus.common.tenancy.dto.UserAuthorityResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Optional;
import java.util.UUID;

@RequiredArgsConstructor
public final class UserAuthorityClient {

    private static final String USER_AUTHORITY_PATH = "/internal/tenants/{tenantId}/members/{userId}/authority";

    private final RestClient restClient;

    public Optional<UserAuthority> find(UUID tenantId, UUID userId) {
        try {
            var response = restClient.get()
                    .uri(USER_AUTHORITY_PATH, tenantId, userId)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .toEntity(UserAuthorityResponse.class);
            var body = response.getBody();
            if (response.getStatusCode() != HttpStatus.OK || body == null
                    || body.organizationAdministrator() == null || body.organizationCreator() == null) {
                throw new InvalidServiceResponseException("Tenancy service did not return user authority");
            }
            return Optional.of(new UserAuthority(
                    Optional.ofNullable(body.tenantRole()), body.organizationAdministrator(), body.organizationCreator()));
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        } catch (RestClientException ex) {
            throw new InvalidServiceResponseException("Tenancy service could not resolve user authority");
        }
    }
}
