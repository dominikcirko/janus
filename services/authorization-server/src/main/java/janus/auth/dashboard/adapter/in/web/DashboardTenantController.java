package janus.auth.dashboard.adapter.in.web;

import janus.auth.dashboard.adapter.in.web.dto.DashboardTenantResponse;
import janus.auth.dashboard.adapter.in.web.mapper.DashboardTenantWebMapper;
import janus.auth.dashboard.application.port.usecase.DashboardTenantUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
public class DashboardTenantController {

    public static final String PATH = "/api/{version}/dashboard/tenants";

    private final DashboardTenantUseCase tenants;
    private final DashboardTenantWebMapper mapper;

    @GetMapping(path = PATH, version = "1+", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<List<DashboardTenantResponse>> getTenants() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(mapper.toResponses(tenants.getTenants()));
    }
}
