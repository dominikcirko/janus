package janus.logging.log.adapter.out.persistence;

import janus.logging.log.adapter.out.persistence.entity.LogEntryEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JpaLogEntryRepository extends JpaRepository<LogEntryEntity, UUID> {

    boolean existsByEventId(String eventId);

    List<LogEntryEntity> findAllByTenantId(String tenantId, Pageable pageable);

    Optional<LogEntryEntity> findByTenantIdAndEventId(String tenantId, String eventId);
}
