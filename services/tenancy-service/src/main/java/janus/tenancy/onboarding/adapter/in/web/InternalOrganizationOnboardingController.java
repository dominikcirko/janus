package janus.tenancy.onboarding.adapter.in.web;

import jakarta.validation.Valid;
import janus.tenancy.onboarding.adapter.in.web.dto.OrganizationOnboardingCompletionRequest;
import janus.tenancy.onboarding.adapter.in.web.dto.OrganizationOnboardingRequest;
import janus.tenancy.onboarding.adapter.in.web.dto.OrganizationOnboardingResponse;
import janus.tenancy.onboarding.adapter.in.web.mapper.OrganizationOnboardingWebMapper;
import janus.tenancy.onboarding.adapter.in.web.security.OrganizationOnboardingAuthenticator;
import janus.tenancy.onboarding.application.port.usecase.OrganizationOnboardingUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping(InternalOrganizationOnboardingController.PATH)
@RequiredArgsConstructor
public class InternalOrganizationOnboardingController {

    public static final String PATH = "/internal/organizations/onboarding";

    private final OrganizationOnboardingUseCase onboarding;
    private final OrganizationOnboardingWebMapper mapper;
    private final OrganizationOnboardingAuthenticator authenticator;

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<OrganizationOnboardingResponse> begin(
            @Valid @RequestBody OrganizationOnboardingRequest request,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        if (!authenticator.isAuthenticated(authorization)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                    .build();
        }
        return ResponseEntity.ok(mapper.toResponse(onboarding.begin(mapper.toInput(request))));
    }

    @PostMapping(value = "/{requestId}/complete", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<OrganizationOnboardingResponse> complete(
            @PathVariable UUID requestId,
            @Valid @RequestBody OrganizationOnboardingCompletionRequest request,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        if (!authenticator.isAuthenticated(authorization)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                    .build();
        }
        return ResponseEntity.ok(mapper.toResponse(onboarding.complete(requestId, request.ownerId())));
    }
}
