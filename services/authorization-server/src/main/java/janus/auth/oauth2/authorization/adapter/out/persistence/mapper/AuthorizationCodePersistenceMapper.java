package janus.auth.oauth2.authorization.adapter.out.persistence.mapper;

import janus.auth.oauth2.authorization.adapter.out.persistence.entity.AuthorizationCodeEntity;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationCodeGrant;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

import java.net.URI;
import java.util.Arrays;
import java.util.Set;

@Mapper(
        componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR,
        imports = {URI.class, Arrays.class, Set.class}
)
public interface AuthorizationCodePersistenceMapper {

    @Mapping(target = "attemptId", source = "id")
    @Mapping(target = "redirectUri", expression = "java(URI.create(entity.getRedirectUri()))")
    @Mapping(target = "scopes", expression = "java(entity.getScope().isEmpty() ? Set.of() : "
            + "Set.copyOf(Arrays.asList(entity.getScope().split(\" \"))))")
    AuthorizationCodeGrant toGrant(AuthorizationCodeEntity entity);
}
