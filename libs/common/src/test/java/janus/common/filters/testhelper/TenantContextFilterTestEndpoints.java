package janus.common.filters.testhelper;

import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
public class TenantContextFilterTestEndpoints {

    public static final String PATH = "/test-tenant-context";
    public static final String TENANT_ENDPOINT = PATH + "/tenant";
    public static final String CONTROLLER_ERROR_ENDPOINT = PATH + "/controller-error";
    public static final String ERROR_MESSAGE_TEMPLATE = "Rejected request for tenant %s";

    @GetMapping(TENANT_ENDPOINT)
    public UUID getCurrentTenant() {
        return TenantContext.currentTenantId();
    }

    @GetMapping(CONTROLLER_ERROR_ENDPOINT)
    public void rejectRequest() {
        throw new InvalidRequestException(ERROR_MESSAGE_TEMPLATE.formatted(TenantContext.currentTenantId()));
    }
}
