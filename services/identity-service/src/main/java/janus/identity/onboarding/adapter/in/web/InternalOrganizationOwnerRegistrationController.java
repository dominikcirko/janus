package janus.identity.onboarding.adapter.in.web;

import jakarta.validation.Valid;
import janus.common.TenantContext;
import janus.identity.onboarding.adapter.in.web.dto.OrganizationOwnerRegistrationRequest;
import janus.identity.onboarding.adapter.in.web.dto.OrganizationOwnerRegistrationResponse;
import janus.identity.onboarding.adapter.in.web.mapper.OrganizationOwnerRegistrationWebMapper;
import janus.identity.onboarding.application.port.usecase.OrganizationOwnerRegistrationUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class InternalOrganizationOwnerRegistrationController {

    public static final String PATH = "/internal/identity/owners/register";

    private final OrganizationOwnerRegistrationUseCase registration;
    private final OrganizationOwnerRegistrationWebMapper mapper;

    @PostMapping(path = PATH, consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public OrganizationOwnerRegistrationResponse registerOwner(
            @Valid @RequestBody OrganizationOwnerRegistrationRequest request) {
        var input = mapper.toInput(request);
        var result = TenantContext.callWithTenant(request.tenantId(), () -> registration.registerOwner(input));
        return mapper.toResponse(result);
    }
}
