package janus.logging.log.application.port.out;

import janus.logging.log.application.port.usecase.model.LogEntry;

public interface LogEntryRepository {

    boolean existsByEventId(String eventId);

    void save(LogEntry entry);
}
