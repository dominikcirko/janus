package janus.identity.user.adapter.in.web.dto;

import jakarta.validation.constraints.NotBlank;

public record PasswordResetRequest(@NotBlank String newPassword) {
}
