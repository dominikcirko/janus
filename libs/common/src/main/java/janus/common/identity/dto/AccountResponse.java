package janus.common.identity.dto;

import java.util.UUID;

public record AccountResponse(UUID userId, String displayName, String email, String pictureUri, boolean active) {
}
