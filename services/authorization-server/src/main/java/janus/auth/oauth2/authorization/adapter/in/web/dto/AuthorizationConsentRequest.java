package janus.auth.oauth2.authorization.adapter.in.web.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record AuthorizationConsentRequest(@NotNull UUID attemptId, @NotNull Boolean approved) {}
