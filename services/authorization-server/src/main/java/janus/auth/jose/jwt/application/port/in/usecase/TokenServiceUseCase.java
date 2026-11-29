package janus.auth.jose.jwt.application.port.in.usecase;

import janus.auth.jose.jwt.domain.model.TokenIssuanceContext;

import java.util.Set;

public interface TokenServiceUseCase {
    String issueGenericJwt(TokenIssuanceContext ctx);
    String issueAccessJwt(TokenIssuanceContext ctx, String clientId, Set<String> grantedScopes);
}
