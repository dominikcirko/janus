package janus.identity.user.adapter.in.web;

import jakarta.validation.Valid;
import janus.common.TenantContext;
import janus.identity.user.adapter.in.web.dto.InternalAuthenticationRequest;
import janus.identity.user.adapter.in.web.dto.InternalAuthenticationResponse;
import janus.identity.user.application.port.usecase.PasswordCredentialUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class InternalAuthenticationController {

    public static final String PATH = "/internal/identity/authenticate";

    private final PasswordCredentialUseCase passwordCredentialUseCase;

    @PostMapping(path = PATH, consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<InternalAuthenticationResponse> authenticate(@Valid @RequestBody InternalAuthenticationRequest request) {
        var userId = TenantContext.callWithTenant(request.tenantId(),
                () -> passwordCredentialUseCase.authenticate(request.email(), request.password()));

        return userId.map(uuid -> ResponseEntity.ok(new InternalAuthenticationResponse(uuid)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.FORBIDDEN).build());
    }
}
