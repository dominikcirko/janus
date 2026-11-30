package janus.identity.user.adapter.in.web;

import jakarta.validation.Valid;
import janus.common.TenantContext;
import janus.identity.user.adapter.in.web.dto.InternalRegistrationRequest;
import janus.identity.user.adapter.in.web.dto.InternalRegistrationResponse;
import janus.identity.user.adapter.in.web.mapper.UserWebMapper;
import janus.identity.user.application.port.usecase.UserRegistrationUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class InternalRegistrationController {

    public static final String PATH = "/internal/identity/register";

    private final UserRegistrationUseCase userRegistrationUseCase;
    private final UserWebMapper userWebMapper;

    @PostMapping(path = PATH, consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<InternalRegistrationResponse> register(
            @Valid @RequestBody InternalRegistrationRequest request) {
        var input = userWebMapper.toCreateInput(request);
        var output = TenantContext.callWithTenant(request.tenantId(),
                () -> userRegistrationUseCase.registerUser(input));

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new InternalRegistrationResponse(output.id()));
    }
}
