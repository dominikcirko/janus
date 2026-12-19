package janus.logging.log.adapter.out.persistence;

import janus.common.exceptionhandler.exception.InvalidRequestException;
import janus.logging.log.adapter.out.persistence.mapper.LogEntryPersistenceMapper;
import janus.logging.log.application.port.out.LogEntryRepository;
import janus.logging.log.application.port.usecase.model.LogEntry;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

@Repository
@RequiredArgsConstructor
public class LogEntryRepositoryAdapter implements LogEntryRepository {

    private static final String ID = "id";
    private static final String OCCURRED_AT = "occurredAt";
    private static final Set<String> SORTABLE_FIELDS = Set.of(ID, "eventId", OCCURRED_AT, "eventType", "sourceService");
    private static final Sort DEFAULT_LOG_ORDER = Sort.by(Sort.Direction.DESC, OCCURRED_AT, ID);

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

    @Override
    public List<LogEntry> findByTenantId(String tenantId, Pageable pageable) {
        if (pageable.getOffset() > Integer.MAX_VALUE) {
            throw new InvalidRequestException("Log page offset exceeds the supported range");
        }
        var sort = pageable.getSortOr(DEFAULT_LOG_ORDER);
        for (var order : sort) {
            if (!SORTABLE_FIELDS.contains(order.getProperty())) {
                throw new InvalidRequestException("Unsupported log sort field: " + order.getProperty());
            }
            if (order.isIgnoreCase() && (ID.equals(order.getProperty()) || OCCURRED_AT.equals(order.getProperty()))) {
                throw new InvalidRequestException("Case-insensitive sorting requires a text field");
            }
        }
        if (sort.getOrderFor(ID) == null) {
            sort = sort.and(Sort.by(Sort.Direction.DESC, ID));
        }
        var request = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);
        return repository.findAllByTenantId(tenantId, request)
                .stream()
                .map(mapper::toLogEntry)
                .toList();
    }

    @Override
    public Optional<LogEntry> findByTenantIdAndEventId(String tenantId, String eventId) {
        return repository.findByTenantIdAndEventId(tenantId, eventId).map(mapper::toLogEntry);
    }
}
