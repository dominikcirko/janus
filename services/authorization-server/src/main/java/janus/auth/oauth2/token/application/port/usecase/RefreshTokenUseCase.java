package janus.auth.oauth2.token.application.port.usecase;

import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.token.application.port.usecase.model.TokenGrant;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface RefreshTokenUseCase {
    String issueInitial(UUID userId, RegisteredClient client, Set<String> scopes);
    String issueForTenant(UUID userId, RegisteredClient client, Set<String> scopes, UUID targetTenantId);

    /**
     * Returns empty on reuse so the caller can commit family revocation before reporting an error.
     */
    Optional<TokenGrant> rotate(String refreshToken, String scope, RegisteredClient client);

    /**
     * Revokes the token's family under the same lock used for rotation.
     * Unknown tokens are ignored; known tokens must belong to the client.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc7009#section-2.1">RFC 7009, Section 2.1</a>
     */
    void revoke(String refreshToken, RegisteredClient client);
}
