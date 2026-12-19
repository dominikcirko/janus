package janus.logging.log.application.port.usecase;

import janus.logging.log.application.port.usecase.model.LogEntry;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface LogEntryUseCase {

    void store(LogEntry entry);

    List<LogEntry> getLogs(Pageable pageable);

    LogEntry getLogEntry(String eventId);
}
