package janus.identity.user.adapter.in.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record InternalAuthenticationRequest(
        @NotNull UUID tenantId,
        @NotBlank String email,
        @NotBlank String password
) {}
