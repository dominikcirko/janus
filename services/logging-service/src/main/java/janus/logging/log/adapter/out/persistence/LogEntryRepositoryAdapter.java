package janus.logging.log.adapter.out.persistence;

import janus.logging.log.adapter.out.persistence.mapper.LogEntryPersistenceMapper;
import janus.logging.log.application.port.out.LogEntryRepository;
import janus.logging.log.application.port.usecase.model.LogEntry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class LogEntryRepositoryAdapter implements LogEntryRepository {

    private final JpaLogEntryRepository repository;
    private final LogEntryPersistenceMapper mapper;

    @Override
    public boolean existsByEventId(String eventId) {
        return repository.existsByEventId(eventId);
    }

    @Override
    public void save(LogEntry entry) {
        repository.save(mapper.toEntity(entry));
    }
}
