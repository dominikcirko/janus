package janus.logging.log.application.service;

import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.ResourceNotFoundException;
import janus.logging.log.application.port.out.LogEntryRepository;
import janus.logging.log.application.port.usecase.LogEntryUseCase;
import janus.logging.log.application.port.usecase.model.LogEntry;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import reactor.core.publisher.Flux;

import java.util.List;

@Service
@RequiredArgsConstructor
public class LogEntryService implements LogEntryUseCase {

    private static final String LOG_ENTRY = "Log entry";

    private final LogEntryRepository repository;
    private final LogStream logStream;

    @Override
    @Transactional
    public void storeAndBroadcast(LogEntry entry) {
        if (repository.existsByEventId(entry.eventId())) {
            return;
        }
        repository.save(entry);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                logStream.broadcast(entry);
            }
        });
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'LOGS_READ') and hasAnyRole('ADMIN', 'OWNER')")
    @Transactional(readOnly = true)
    public List<LogEntry> getLogs(Pageable pageable) {
        return repository.findByTenantId(TenantContext.currentTenantId().toString(), pageable);
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'LOGS_READ') and hasAnyRole('ADMIN', 'OWNER')")
    public Flux<LogEntry> streamLogs() {
        return logStream.stream(TenantContext.currentTenantId());
    }

    @Override
    @PreAuthorize("@scopeAccess.require(authentication, 'LOGS_READ') and hasAnyRole('ADMIN', 'OWNER')")
    @Transactional(readOnly = true)
    public LogEntry getLogEntry(String eventId) {
        return repository.findByTenantIdAndEventId(TenantContext.currentTenantId().toString(), eventId)
                .orElseThrow(() -> new ResourceNotFoundException(LOG_ENTRY, "eventId", eventId));
    }
}
