package janus.auth.oauth2.token.application.port.usecase;

import janus.auth.oauth2.token.application.port.usecase.model.TokenRevocationInput;

public interface TokenRevocationUseCase {
    void revoke(TokenRevocationInput input);
}
