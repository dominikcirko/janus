package janus.tenancy.onboarding.adapter.in.web.mapper;

import janus.tenancy.onboarding.adapter.in.web.dto.OrganizationOnboardingRequest;
import janus.tenancy.onboarding.adapter.in.web.dto.OrganizationOnboardingResponse;
import janus.tenancy.onboarding.application.port.usecase.model.OrganizationOnboarding;
import janus.tenancy.onboarding.application.port.usecase.model.OrganizationOnboardingInput;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(
        componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR
)
public interface OrganizationOnboardingWebMapper {

    OrganizationOnboardingInput toInput(OrganizationOnboardingRequest request);
    OrganizationOnboardingResponse toResponse(OrganizationOnboarding onboarding);
}
