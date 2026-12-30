package janus.tenancy.account.application.port.usecase.model;

import java.util.UUID;

public record MemberAccount(UUID userId, String displayName, String email, String pictureUri, boolean active) {
}
