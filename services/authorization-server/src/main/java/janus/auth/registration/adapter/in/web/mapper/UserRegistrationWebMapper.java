package janus.auth.registration.adapter.in.web.mapper;

import janus.auth.registration.adapter.in.web.dto.UserRegistrationRequest;
import janus.auth.registration.application.port.usecase.model.UserRegistrationInput;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(
        componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR
)
public interface UserRegistrationWebMapper {

    UserRegistrationInput toInput(UserRegistrationRequest request);
}
