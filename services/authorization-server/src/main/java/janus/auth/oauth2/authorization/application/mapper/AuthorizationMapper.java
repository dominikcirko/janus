package janus.auth.oauth2.authorization.application.mapper;

import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationOutput;
import janus.auth.oauth2.authorization.application.port.usecase.model.PendingAuthorization;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(
        componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR
)
public interface AuthorizationMapper {

    @Mapping(target = "validatedRedirectUri", source = "pendingAuthorization.redirectUri")
    @Mapping(target = "state", source = "pendingAuthorization.state")
    AuthorizationOutput toOutput(PendingAuthorization pendingAuthorization, String code);
}
