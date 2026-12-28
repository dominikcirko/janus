package janus.auth.registration.adapter.in.web;

import jakarta.validation.Valid;
import janus.auth.registration.adapter.in.web.dto.UserRegistrationRequest;
import janus.auth.registration.adapter.in.web.dto.UserRegistrationResponse;
import janus.auth.registration.adapter.in.web.mapper.UserRegistrationWebMapper;
import janus.auth.registration.application.port.usecase.UserRegistrationUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class UserRegistrationController {

    public static final String PATH = "/api/{version}/users/register";

    private final UserRegistrationUseCase userRegistrationUseCase;
    private final UserRegistrationWebMapper userRegistrationWebMapper;

    @PostMapping(path = PATH, version = "1+", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<UserRegistrationResponse> register(@Valid @RequestBody UserRegistrationRequest request) {
        var input = userRegistrationWebMapper.toInput(request);
        var userId = userRegistrationUseCase.register(request.clientId(), input);

        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(new UserRegistrationResponse(userId));
    }
}
