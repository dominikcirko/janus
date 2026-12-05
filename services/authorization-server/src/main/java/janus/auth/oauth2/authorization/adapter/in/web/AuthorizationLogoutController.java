package janus.auth.oauth2.authorization.adapter.in.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.WebUtils;

import java.time.Duration;

@RestController
public class AuthorizationLogoutController {

    public static final String PATH = "/oauth2/logout";

    @PostMapping(PATH)
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session != null) {
            synchronized (WebUtils.getSessionMutex(session)) {
                session.invalidate();
            }
        }

        var configuration = request.getServletContext().getSessionCookieConfig();
        var cookie = ResponseCookie.from(configuration.getName(), "")
                .path(configuration.getPath())
                .domain(configuration.getDomain())
                .httpOnly(configuration.isHttpOnly())
                .secure(configuration.isSecure())
                .maxAge(Duration.ZERO)
                .build();
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .cacheControl(CacheControl.noStore())
                .build();
    }
}
