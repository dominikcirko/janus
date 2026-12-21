package janus.logging.log.adapter.out.persistence.mapper;

import janus.logging.log.adapter.out.persistence.entity.LogEntryEntity;
import janus.logging.log.application.port.usecase.model.LogEntry;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface LogEntryPersistenceMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "modifiedBy", ignore = true)
    LogEntryEntity toEntity(LogEntry entry);

    LogEntry toLogEntry(LogEntryEntity entity);
}
