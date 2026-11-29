package janus.auth.oauth2.token.application.port.usecase;

import janus.auth.oauth2.token.application.port.usecase.model.TokenInput;
import janus.auth.oauth2.token.application.port.usecase.model.TokenOutput;

public interface TokenExchangeUseCase {
    TokenOutput exchange(TokenInput input);
}
