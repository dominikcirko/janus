package janus.identity.onboarding.adapter.out.persistence.mapper;

import janus.identity.onboarding.adapter.out.persistence.entity.OrganizationOwnerRegistrationEntity;
import janus.identity.onboarding.application.port.usecase.model.OrganizationOwnerRegistration;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface OrganizationOwnerRegistrationPersistenceMapper {

    @Mapping(target = "tenantId", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "modifiedBy", ignore = true)
    OrganizationOwnerRegistrationEntity toEntity(OrganizationOwnerRegistration registration);
    OrganizationOwnerRegistration toRegistration(OrganizationOwnerRegistrationEntity entity);
}
