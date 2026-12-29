package janus.auth.oauth2.authorization.adapter.in.web.dto;

import java.net.URI;

public record AuthorizationCompletionResponse(URI redirectUrl) {
}
