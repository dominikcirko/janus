package janus.logging.log.application.port.usecase;

import janus.logging.log.application.port.usecase.model.LogEntry;
import org.springframework.data.domain.Pageable;
import reactor.core.publisher.Flux;

import java.util.List;

public interface LogEntryUseCase {

    void storeAndBroadcast(LogEntry entry);

    List<LogEntry> getLogs(Pageable pageable);

    Flux<LogEntry> streamLogs();

    LogEntry getLogEntry(String eventId);
}
