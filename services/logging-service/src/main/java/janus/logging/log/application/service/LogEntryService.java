package janus.logging.log.application.service;

import janus.logging.log.application.port.out.LogEntryRepository;
import janus.logging.log.application.port.usecase.LogEntryUseCase;
import janus.logging.log.application.port.usecase.model.LogEntry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class LogEntryService implements LogEntryUseCase {

    private final LogEntryRepository repository;

    @Override
    @Transactional
    public void store(LogEntry entry) {
        if (repository.existsByEventId(entry.eventId())) {
            return;
        }
        repository.save(entry);
    }
}
