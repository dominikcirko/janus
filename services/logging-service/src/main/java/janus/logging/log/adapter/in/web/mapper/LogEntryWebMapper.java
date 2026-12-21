package janus.logging.log.adapter.in.web.mapper;

import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.Timestamp;
import janus.events.v1.SecurityEvent;
import janus.logging.log.adapter.in.web.dto.LogEntryResponse;
import janus.logging.log.adapter.in.web.dto.details.LogEventDetails;
import janus.logging.log.adapter.in.web.dto.details.LoginFailedDetails;
import janus.logging.log.adapter.in.web.exception.LogEntryReadException;
import janus.logging.log.application.port.usecase.model.LogEntry;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

import java.time.Instant;
import java.util.List;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public abstract class LogEntryWebMapper {

    public LogEntryResponse toResponse(LogEntry entry) {
        try {
            return toResponse(SecurityEvent.parseFrom(entry.payload()));
        } catch (InvalidProtocolBufferException ex) {
            throw new LogEntryReadException(entry.eventId(), ex);
        }
    }

    public abstract List<LogEntryResponse> toResponse(List<LogEntry> entries);

    @Mapping(target = "actorType", source = "actor.type")
    @Mapping(target = "actorId", source = "actor.id")
    @Mapping(target = "targetType", source = "target.type")
    @Mapping(target = "targetId", source = "target.id")
    @Mapping(target = "ipAddress", source = "requestContext.ipAddress")
    @Mapping(target = "userAgent", source = "requestContext.userAgent")
    @Mapping(target = "details", source = "event")
    protected abstract LogEntryResponse toResponse(SecurityEvent event);

    protected LogEventDetails toDetails(SecurityEvent event) {
        return switch (event.getDetailsCase()) {
            case LOGIN_FAILED -> new LoginFailedDetails(event.getLoginFailed().getReason().name());
            case DETAILS_NOT_SET -> null;
        };
    }

    protected Instant toInstant(Timestamp timestamp) {
        return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos());
    }
}
