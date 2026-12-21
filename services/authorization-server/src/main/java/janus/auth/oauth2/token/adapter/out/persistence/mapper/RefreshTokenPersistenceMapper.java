package janus.auth.oauth2.token.adapter.out.persistence.mapper;

import janus.auth.oauth2.token.adapter.out.persistence.entity.RefreshTokenEntity;
import janus.auth.oauth2.token.adapter.out.persistence.entity.RefreshTokenFamilyEntity;
import janus.auth.oauth2.token.application.port.usecase.model.RefreshToken;
import janus.auth.oauth2.token.application.port.usecase.model.RefreshTokenGrant;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

import java.util.Arrays;
import java.util.Set;

@Mapper(
        componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR,
        imports = {Arrays.class, Set.class}
)
public interface RefreshTokenPersistenceMapper {

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "tenantId", ignore = true)
    @Mapping(target = "revokedAt", ignore = true)
    @Mapping(target = "scope", expression = "java(String.join(\" \", grant.scopes()))")
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "createdBy", ignore = true)
    @Mapping(target = "modifiedBy", ignore = true)
    RefreshTokenFamilyEntity toFamily(RefreshTokenGrant grant);

    @Mapping(target = "scopes", expression = "java(entity.getScope().isEmpty() ? Set.of() : "
            + "Set.copyOf(Arrays.asList(entity.getScope().split(\" \"))))")
    RefreshTokenGrant toGrant(RefreshTokenFamilyEntity entity);

    @Mapping(target = "familyId", source = "family.id")
    @Mapping(target = "grant", source = "family")
    @Mapping(target = "revokedAt", source = "family.revokedAt")
    RefreshToken toToken(RefreshTokenEntity entity);
}
