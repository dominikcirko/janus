package janus.auth.oauth2.token.adapter.in.web;

import janus.auth.oauth2.token.application.port.usecase.TokenRevocationUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping(TokenRevocationController.PATH)
public class TokenRevocationController {

    public static final String PATH = "/oauth2/revoke";

    private final TokenRevocationUseCase tokenRevocationUseCase;
    private final TokenRequestReader tokenRequestReader;

    /**
     * Acknowledges revoked and unknown refresh tokens with the same empty success response.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc7009#section-2.2">RFC 7009, Section 2.2</a>
     */
    @PostMapping(consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ResponseEntity<Void> revoke(
            @RequestBody(required = false) MultiValueMap<String, String> parameters,
            @RequestHeader HttpHeaders headers) {
        var input = tokenRequestReader.readRevocation(parameters, headers.getOrEmpty(HttpHeaders.AUTHORIZATION));
        tokenRevocationUseCase.revoke(input);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.PRAGMA, "no-cache")
                .build();
    }
}
