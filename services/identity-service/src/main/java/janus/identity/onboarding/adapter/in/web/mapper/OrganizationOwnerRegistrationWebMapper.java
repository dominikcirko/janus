package janus.identity.onboarding.adapter.in.web.mapper;

import janus.identity.onboarding.adapter.in.web.dto.OrganizationOwnerRegistrationRequest;
import janus.identity.onboarding.adapter.in.web.dto.OrganizationOwnerRegistrationResponse;
import janus.identity.onboarding.application.port.usecase.model.OrganizationOwnerRegistration;
import janus.identity.onboarding.application.port.usecase.model.OrganizationOwnerRegistrationInput;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface OrganizationOwnerRegistrationWebMapper {

    OrganizationOwnerRegistrationInput toInput(OrganizationOwnerRegistrationRequest request);
    OrganizationOwnerRegistrationResponse toResponse(OrganizationOwnerRegistration registration);
}
