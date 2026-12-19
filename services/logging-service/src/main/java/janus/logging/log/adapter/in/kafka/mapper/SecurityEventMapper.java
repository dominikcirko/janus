package janus.logging.log.adapter.in.kafka.mapper;

import com.google.protobuf.Timestamp;
import janus.events.v1.SecurityEvent;
import janus.logging.log.application.port.usecase.model.LogEntry;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

import java.time.Instant;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface SecurityEventMapper {

    @Mapping(target = "payload", expression = "java(event.toByteArray())")
    LogEntry toLogEntry(SecurityEvent event);

    default Instant toInstant(Timestamp timestamp) {
        return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos());
    }
}
