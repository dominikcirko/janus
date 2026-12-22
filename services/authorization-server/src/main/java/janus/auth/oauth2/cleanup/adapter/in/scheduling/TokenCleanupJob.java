package janus.auth.oauth2.cleanup.adapter.in.scheduling;

import janus.auth.properties.TokenCleanupProperties;
import janus.auth.oauth2.cleanup.application.port.usecase.TokenCleanupUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
@RequiredArgsConstructor
public class TokenCleanupJob {

    private final TokenCleanupUseCase cleanupService;
    private final TokenCleanupProperties properties;

    @Scheduled(fixedDelayString = "${janus.oauth2.cleanup.interval}")
    void cleanup() {
        cleanupService.cleanup(Instant.now(), properties.batchSize());
    }
}
