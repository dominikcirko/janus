package janus.auth.oauth2.token.adapter.in.web;

import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.token.adapter.in.web.dto.ClientCredentials;
import janus.auth.oauth2.token.application.port.usecase.model.TokenInput;
import janus.auth.oauth2.token.application.port.usecase.model.TokenRevocationInput;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.auth.oauth2.token.domain.exception.TokenException;
import org.springframework.stereotype.Component;
import org.springframework.util.MultiValueMap;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

@Component
public class TokenRequestReader {

    private static final String BASIC_PREFIX = "Basic ";

    TokenInput read(MultiValueMap<String, String> parameters, List<String> authorizationHeaders) {
        String grantType = readParameter(parameters, "grant_type");
        String code = readParameter(parameters, "code");
        String redirectUri = readParameter(parameters, "redirect_uri");
        String codeVerifier = readParameter(parameters, "code_verifier");
        String refreshToken = readParameter(parameters, "refresh_token");
        String scope = readParameter(parameters, "scope");
        ClientCredentials credentials = readClientCredentials(parameters, authorizationHeaders);

        return new TokenInput(grantType, code, redirectUri, codeVerifier, credentials.clientId(),
                credentials.clientSecret(), credentials.authenticationMethod(), refreshToken, scope);
    }

    TokenRevocationInput readRevocation(MultiValueMap<String, String> parameters, List<String> authorizationHeaders) {
        String token = readParameter(parameters, "token");
        String tokenTypeHint = readParameter(parameters, "token_type_hint");
        ClientCredentials credentials = readClientCredentials(parameters, authorizationHeaders);
        return new TokenRevocationInput(token, tokenTypeHint, credentials.clientId(), credentials.clientSecret(),
                credentials.authenticationMethod());
    }

    private ClientCredentials readClientCredentials(MultiValueMap<String, String> parameters,
                                                  List<String> authorizationHeaders) {
        String clientId = readParameter(parameters, "client_id");
        String clientSecret = readParameter(parameters, "client_secret");

        ClientCredentials credentials = readBasicCredentials(authorizationHeaders);
        if (credentials != null) {
            if (clientSecret != null) {
                throw new TokenException(TokenError.INVALID_REQUEST, "Only one client authentication method is allowed");
            }
            if (clientId != null && !clientId.equals(credentials.clientId())) {
                throw new TokenException(TokenError.INVALID_REQUEST, "Conflicting client identifiers");
            }
            return credentials;
        } else if (clientSecret != null) {
            throw new TokenException(TokenError.INVALID_CLIENT, "Client secrets must be sent using HTTP Basic authentication");
        }

        return new ClientCredentials(clientId, null, ClientAuthenticationMethod.NONE);
    }

    /**
     * Rejects repeated token parameters and treats empty values as omitted.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-3.2">RFC 6749, Section 3.2</a>
     */
    private String readParameter(MultiValueMap<String, String> parameters, String name) {
        if (parameters == null) {
            return null;
        }
        var values = parameters.get(name);
        if (values == null) {
            return null;
        }
        if (values.size() != 1) {
            throw new TokenException(TokenError.INVALID_REQUEST, name + " must appear only once");
        }
        String value = values.getFirst();
        if (value == null || value.isEmpty()) {
            return null;
        }
        return value;
    }

    /**
     * Decodes HTTP Basic, then form-decodes each credential because OAuth clients
     * encode their identifier and secret separately before constructing the Basic value.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-2.3.1">RFC 6749, Section 2.3.1</a>
     */
    private ClientCredentials readBasicCredentials(List<String> authorizationHeaders) {
        if (authorizationHeaders.isEmpty()) {
            return null;
        }
        if (authorizationHeaders.size() != 1) {
            throw new TokenException(TokenError.INVALID_REQUEST, "Only one Authorization header is allowed");
        }

        String authorization = authorizationHeaders.getFirst();
        if (!authorization.regionMatches(true, 0, BASIC_PREFIX, 0, BASIC_PREFIX.length())) {
            throw new TokenException(TokenError.INVALID_CLIENT, "HTTP Basic client authentication is required");
        }

        try {
            String encodedCredentials = authorization.substring(BASIC_PREFIX.length()).strip();
            String credentials = new String(Base64.getDecoder().decode(encodedCredentials), StandardCharsets.UTF_8);
            int separator = credentials.indexOf(':');
            if (separator <= 0) {
                throw new TokenException(TokenError.INVALID_CLIENT, "Invalid HTTP Basic credentials");
            }
            String clientId = URLDecoder.decode(credentials.substring(0, separator), StandardCharsets.UTF_8);
            String clientSecret = URLDecoder.decode(credentials.substring(separator + 1), StandardCharsets.UTF_8);
            return new ClientCredentials(clientId, clientSecret, ClientAuthenticationMethod.CLIENT_SECRET_BASIC);
        } catch (IllegalArgumentException ex) {
            throw new TokenException(TokenError.INVALID_CLIENT, "Invalid HTTP Basic credentials");
        }
    }
}
