package janus.auth.oauth2.client.adapter.out.persistence.mapper;

import janus.auth.oauth2.client.adapter.out.persistence.entity.RegisteredClientEntity;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import org.mapstruct.Mapper;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(
        componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR
)
public interface RegisteredClientPersistenceMapper {

    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "modifiedBy", ignore = true)
    RegisteredClientEntity toEntity(RegisteredClient client);

    @Mapping(target = "clientIdIssuedAt", source = "createdAt")
    RegisteredClient toClient(RegisteredClientEntity entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "redirectUris", source = "redirectUris")
    @Mapping(target = "clientName", source = "clientName")
    @Mapping(target = "clientUri", source = "clientUri")
    @Mapping(target = "scopes", source = "scopes")
    @Mapping(target = "description", source = "description")
    void updateMetadata(RegisteredClient client, @MappingTarget RegisteredClientEntity entity);
}
