package janus.auth.onboarding.adapter.in.web;

import jakarta.validation.Valid;
import janus.auth.onboarding.adapter.in.web.dto.OrganizationRegistrationRequest;
import janus.auth.onboarding.adapter.in.web.dto.OrganizationRegistrationResponse;
import janus.auth.onboarding.adapter.in.web.mapper.OrganizationRegistrationWebMapper;
import janus.auth.onboarding.application.port.usecase.OrganizationRegistrationUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class OrganizationRegistrationController {

    public static final String PATH = "/api/{version}/organizations/register";

    private final OrganizationRegistrationUseCase registration;
    private final OrganizationRegistrationWebMapper mapper;

    @PostMapping(path = PATH, version = "1+", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<OrganizationRegistrationResponse> register(
            @Valid @RequestBody OrganizationRegistrationRequest request) {
        var output = registration.register(mapper.toInput(request));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(mapper.toResponse(output));
    }
}
