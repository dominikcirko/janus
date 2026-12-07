package janus.auth.oauth2.cleanup.application.service;

import janus.auth.oauth2.cleanup.application.port.out.TokenCleanupRepository;
import janus.auth.oauth2.cleanup.application.port.usecase.TokenCleanupUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class TokenCleanupService implements TokenCleanupUseCase {

    private final TokenCleanupRepository repository;

    @Override
    public void cleanup(Instant cutoff, int batchSize) {
        repository.deleteExpired(cutoff, batchSize);
    }
}
