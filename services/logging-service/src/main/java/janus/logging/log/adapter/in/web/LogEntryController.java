package janus.logging.log.adapter.in.web;

import janus.logging.log.adapter.in.web.dto.LogEntryResponse;
import janus.logging.log.adapter.in.web.mapper.LogEntryWebMapper;
import janus.logging.log.application.port.usecase.LogEntryUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping(LogEntryController.PATH)
@RequiredArgsConstructor
public class LogEntryController {

    public static final String PATH = "/api/{version}/logs";

    private final LogEntryUseCase logEntries;
    private final LogEntryWebMapper mapper;

    @GetMapping(version = "1+", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<LogEntryResponse>> getLogs(Pageable pageable) {
        var entries = logEntries.getLogs(pageable);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(mapper.toResponse(entries));
    }

    @GetMapping(value = "/{eventId}", version = "1+", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<LogEntryResponse> getLogEntry(@PathVariable String eventId) {
        var entry = logEntries.getLogEntry(eventId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(mapper.toResponse(entry));
    }
}
