package janus.tenancy.onboarding.adapter.out.persistence.mapper;

import janus.tenancy.onboarding.adapter.out.persistence.entity.OrganizationOnboardingEntity;
import janus.tenancy.onboarding.application.port.usecase.model.OrganizationOnboarding;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface OrganizationOnboardingPersistenceMapper {

    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "modifiedBy", ignore = true)
    OrganizationOnboardingEntity toEntity(OrganizationOnboarding onboarding);
    OrganizationOnboarding toOnboarding(OrganizationOnboardingEntity entity);
}
