package janus.auth.oauth2.token.adapter.in.web;

import janus.auth.oauth2.token.adapter.in.web.dto.TokenResponse;
import janus.auth.oauth2.token.application.port.usecase.TokenExchangeUseCase;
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
@RequestMapping(TokenController.PATH)
public class TokenController {

    public static final String PATH = "/oauth2/token";

    private final TokenExchangeUseCase tokenExchangeUseCase;
    private final TokenRequestReader tokenRequestReader;

    @PostMapping(consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TokenResponse> token(
            @RequestBody(required = false) MultiValueMap<String, String> parameters,
            @RequestHeader HttpHeaders headers) {
        var input = tokenRequestReader.read(parameters, headers.getOrEmpty(HttpHeaders.AUTHORIZATION));
        var output = tokenExchangeUseCase.exchange(input);
        var response = new TokenResponse(output.accessToken(), output.tokenType(), output.expiresIn(),
                String.join(" ", output.scopes()), output.refreshToken());

        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.PRAGMA, "no-cache")
                .body(response);
    }
}
