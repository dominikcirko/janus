package janus.common.identity.dto;

import java.util.Set;
import java.util.UUID;

public record AccountSearchRequest(Set<UUID> excludedUserIds, String query) {
}
