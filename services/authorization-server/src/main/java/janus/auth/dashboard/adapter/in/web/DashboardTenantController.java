package janus.auth.dashboard.adapter.in.web;

import janus.auth.dashboard.adapter.in.web.dto.DashboardTenantResponse;
import janus.auth.dashboard.adapter.in.web.mapper.DashboardTenantWebMapper;
import janus.auth.dashboard.application.port.usecase.DashboardTenantUseCase;
import janus.auth.oauth2.token.adapter.in.web.dto.TokenResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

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

    @PostMapping(path = PATH + "/{tenantId}/select", version = "1+", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TokenResponse> selectTenant(@PathVariable UUID tenantId) {
        var output = tenants.selectTenant(tenantId);
        var response = new TokenResponse(output.accessToken(), output.tokenType(), output.expiresIn(),
                String.join(" ", output.scopes()), output.refreshToken());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.PRAGMA, "no-cache").body(response);
    }
}
