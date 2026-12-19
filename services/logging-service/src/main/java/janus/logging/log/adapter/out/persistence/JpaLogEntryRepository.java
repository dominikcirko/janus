package janus.logging.log.adapter.out.persistence;

import janus.logging.log.adapter.out.persistence.entity.LogEntryEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface JpaLogEntryRepository extends JpaRepository<LogEntryEntity, UUID> {

    boolean existsByEventId(String eventId);
}
