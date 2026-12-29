package janus.auth.dashboard.adapter.in.web;

import janus.auth.dashboard.adapter.in.web.dto.DashboardLoginResponse;
import janus.auth.dashboard.application.port.usecase.DashboardLoginUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class DashboardLoginController {

    public static final String PATH = "/api/{version}/dashboard/login";

    private final DashboardLoginUseCase dashboardLogin;

    @GetMapping(path = PATH, version = "1+", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<DashboardLoginResponse> getLogin() {
        var login = dashboardLogin.getLogin();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new DashboardLoginResponse(login.clientId(), login.issuer()));
    }
}
