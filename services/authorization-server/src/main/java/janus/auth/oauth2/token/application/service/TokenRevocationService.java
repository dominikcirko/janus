package janus.auth.oauth2.token.application.service;

import janus.auth.oauth2.client.application.service.ClientTenantResolver;
import janus.auth.oauth2.token.application.port.usecase.RefreshTokenUseCase;
import janus.auth.oauth2.token.application.port.usecase.TokenRevocationUseCase;
import janus.auth.oauth2.token.application.port.usecase.model.TokenRevocationInput;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.auth.oauth2.token.domain.exception.TokenException;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TokenRevocationService implements TokenRevocationUseCase {

    private final TokenClientAuthenticator clientAuthenticator;
    private final ClientTenantResolver clientTenantResolver;
    private final RefreshTokenUseCase refreshTokenService;
    private final PlatformTransactionManager transactionManager;

    /**
     * Revokes refresh-token families; access JWTs remain valid until expiry.
     * Token type hints are ignored so a misleading hint cannot prevent refresh-token lookup.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc7009#section-2.1">RFC 7009, Section 2.1</a>
     */
    @Override
    public void revoke(TokenRevocationInput input) {
        if (input == null || input.token() == null || input.token().isBlank()) {
            throw new TokenException(TokenError.INVALID_REQUEST, "token is required");
        }
        if (input.clientId() == null || input.clientId().isBlank()) {
            throw new TokenException(TokenError.INVALID_REQUEST, "client_id is required");
        }
        if (input.authenticationMethod() == null) {
            throw new TokenException(TokenError.INVALID_REQUEST, "Client authentication method is required");
        }

        UUID tenantId;
        try {
            tenantId = clientTenantResolver.resolveClientTenant(input.clientId());
        } catch (InvalidRequestException ex) {
            throw new TokenException(TokenError.INVALID_CLIENT, "Invalid client credentials");
        }

        var transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        // bind the tenant before the transaction opens Hibernate's session.
        TenantContext.callWithTenant(tenantId, () -> transaction.execute(_ -> {
            var client = clientAuthenticator.authenticate(
                    input.clientId(), input.clientSecret(), input.authenticationMethod());
            if (input.token().indexOf('.') >= 0) {
                throw new TokenException(TokenError.UNSUPPORTED_TOKEN_TYPE, "Access token revocation is not supported");
            }
            refreshTokenService.revoke(input.token(), client);
            return null;
        }));
    }
}
