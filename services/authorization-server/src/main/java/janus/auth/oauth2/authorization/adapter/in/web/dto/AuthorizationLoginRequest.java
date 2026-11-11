package janus.auth.oauth2.authorization.adapter.in.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record AuthorizationLoginRequest(
        @NotNull UUID attemptId,
        @NotBlank String email,
        @NotBlank String password
) {}
