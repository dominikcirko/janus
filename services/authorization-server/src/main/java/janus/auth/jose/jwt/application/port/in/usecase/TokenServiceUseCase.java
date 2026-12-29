package janus.auth.jose.jwt.application.port.in.usecase;

import janus.auth.jose.jwt.domain.model.TokenIssuanceContext;

import java.util.Set;
import java.util.UUID;

public interface TokenServiceUseCase {
    String issueGenericJwt(TokenIssuanceContext ctx);
    String issueAccessJwt(TokenIssuanceContext ctx, String clientId, Set<String> grantedScopes);
    String issueAccessJwt(TokenIssuanceContext ctx, String clientId, Set<String> grantedScopes, UUID tenantId);
}
