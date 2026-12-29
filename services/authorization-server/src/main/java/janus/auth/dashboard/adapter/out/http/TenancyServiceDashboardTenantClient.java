package janus.auth.dashboard.adapter.out.http;

import janus.auth.dashboard.application.port.out.DashboardTenantLookup;
import janus.auth.dashboard.application.port.usecase.model.DashboardTenant;
import janus.common.exceptionhandler.exception.InvalidServiceResponseException;
import janus.common.tenancy.dto.TenantAccessResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@RequiredArgsConstructor
public final class TenancyServiceDashboardTenantClient implements DashboardTenantLookup {

    private static final String PATH = "/internal/tenants";

    private final RestClient restClient;

    @Override
    public List<DashboardTenant> findByUserId(UUID userId) {
        try {
            var response = restClient.get()
                    .uri(builder -> builder.path(PATH).queryParam("userId", userId).build())
                    .accept(MediaType.APPLICATION_JSON).retrieve().toEntity(TenantAccessResponse[].class);
            var body = response.getBody();
            if (response.getStatusCode() != HttpStatus.OK || body == null) {
                throw new InvalidServiceResponseException("Tenancy service did not return accessible tenants");
            }
            return Arrays.stream(body).map(this::toTenant).toList();
        } catch (RestClientException _) {
            throw new InvalidServiceResponseException("Tenancy service could not return accessible tenants");
        }
    }

    private DashboardTenant toTenant(TenantAccessResponse tenant) {
        if (tenant == null || tenant.tenantId() == null || tenant.organizationId() == null || tenant.role() == null
                || tenant.organizationName() == null || tenant.organizationName().isBlank()
                || tenant.tenantName() == null || tenant.tenantName().isBlank()
                || tenant.environment() == null || tenant.environment().isBlank()) {
            throw new InvalidServiceResponseException("Tenancy service returned invalid tenant access details");
        }
        return new DashboardTenant(tenant.tenantId(), tenant.organizationId(), tenant.organizationName(),
                tenant.tenantName(), tenant.environment(), tenant.role());
    }
}
