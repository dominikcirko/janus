package janus.auth.oauth2.client.adapter.in.web.mapper;

import janus.auth.oauth2.client.adapter.in.web.dto.RegisteredClientRequest;
import janus.auth.oauth2.client.adapter.in.web.dto.RegisteredClientResponse;
import janus.auth.oauth2.client.adapter.in.web.dto.RegisteredClientMetadataResponse;
import janus.auth.oauth2.client.adapter.in.web.dto.RegisteredClientUpdateRequest;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClientCreateInput;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClientOutput;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClientMetadataOutput;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClientUpdateInput;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

@Mapper(
        componentModel = MappingConstants.ComponentModel.SPRING,
        unmappedTargetPolicy = ReportingPolicy.ERROR
)
public interface RegisteredClientWebMapper {

    RegisteredClientCreateInput toInput(RegisteredClientRequest request);

    RegisteredClientResponse toResponse(RegisteredClientOutput output);

    RegisteredClientUpdateInput toInput(RegisteredClientUpdateRequest request);

    RegisteredClientMetadataResponse toMetadataResponse(RegisteredClientMetadataOutput output);
}
