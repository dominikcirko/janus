package janus.logging.log.application.port.out;

import janus.logging.log.application.port.usecase.model.LogEntry;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

public interface LogEntryRepository {

    boolean existsByEventId(String eventId);

    void save(LogEntry entry);

    List<LogEntry> findByTenantId(String tenantId, Pageable pageable);

    Optional<LogEntry> findByTenantIdAndEventId(String tenantId, String eventId);
}
