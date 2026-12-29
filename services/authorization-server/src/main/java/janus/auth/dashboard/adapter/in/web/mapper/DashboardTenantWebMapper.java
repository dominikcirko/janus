package janus.auth.dashboard.adapter.in.web.mapper;

import janus.auth.dashboard.adapter.in.web.dto.DashboardTenantResponse;
import janus.auth.dashboard.application.port.usecase.model.DashboardTenant;
import org.mapstruct.Mapper;
import org.mapstruct.MappingConstants;
import org.mapstruct.ReportingPolicy;

import java.util.List;

@Mapper(componentModel = MappingConstants.ComponentModel.SPRING, unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface DashboardTenantWebMapper {

    List<DashboardTenantResponse> toResponses(List<DashboardTenant> tenants);
}
