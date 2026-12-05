package janus.auth.oauth2.authorization.adapter.in.web.dto;

import java.util.UUID;

public record PendingAuthorizationResponse(UUID attemptId, String csrfToken, String csrfHeaderName) {}
