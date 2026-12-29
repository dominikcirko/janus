package janus.auth.oauth2.token.application.port.usecase;

import janus.auth.oauth2.token.application.port.usecase.model.TokenInput;
import janus.auth.oauth2.token.application.port.usecase.model.TokenOutput;
import java.util.UUID;

public interface TokenExchangeUseCase {
    TokenOutput exchange(TokenInput input);
    TokenOutput selectTenant(UUID userId, UUID tenantId);
}
