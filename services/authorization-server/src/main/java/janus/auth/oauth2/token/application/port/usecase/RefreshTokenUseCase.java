package janus.auth.oauth2.token.application.port.usecase;

import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.token.application.port.usecase.model.TokenGrant;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface RefreshTokenUseCase {
    String issueInitial(UUID userId, RegisteredClient client, Set<String> scopes);

    /**
     * Returns empty on reuse so the caller can commit family revocation before reporting an error.
     */
    Optional<TokenGrant> rotate(String refreshToken, String scope, RegisteredClient client);
}
