package janus.auth.oauth2.cleanup.application.service;

import janus.auth.oauth2.authorization.application.port.out.AuthorizationCodeRepository;
import janus.auth.oauth2.cleanup.application.port.usecase.TokenCleanupUseCase;
import janus.auth.oauth2.token.application.port.out.RefreshTokenRepository;
import janus.common.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TokenCleanupService implements TokenCleanupUseCase {

    private final AuthorizationCodeRepository authorizationCodeRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PlatformTransactionManager transactionManager;

    @Override
    public void cleanup(UUID tenantId, Instant cutoff, int batchSize) {
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        // bind the tenant before the transaction opens Hibernate's session
        TenantContext.callWithTenant(tenantId, () -> transaction.execute(_ -> {
            authorizationCodeRepository.deleteExpired(cutoff, batchSize);
            refreshTokenRepository.deleteExpiredFamilies(cutoff, batchSize);
            return null;
        }));
    }
}
