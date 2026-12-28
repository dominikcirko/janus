package janus.auth.onboarding.adapter.in.web.mapper;

import janus.auth.onboarding.adapter.in.web.dto.OrganizationRegistrationRequest;
import janus.auth.onboarding.adapter.in.web.dto.OrganizationRegistrationResponse;
import janus.auth.onboarding.application.port.usecase.model.OrganizationRegistrationInput;
import janus.auth.onboarding.application.port.usecase.model.OrganizationRegistrationOutput;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface OrganizationRegistrationWebMapper {

    OrganizationRegistrationInput toInput(OrganizationRegistrationRequest request);
    OrganizationRegistrationResponse toResponse(OrganizationRegistrationOutput output);
}
