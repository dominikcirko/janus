package janus.logging.log.application.port.usecase;

import janus.logging.log.application.port.usecase.model.LogEntry;

public interface LogEntryUseCase {

    void store(LogEntry entry);
}
