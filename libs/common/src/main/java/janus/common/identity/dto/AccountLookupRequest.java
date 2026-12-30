package janus.common.identity.dto;

import java.util.Set;
import java.util.UUID;

public record AccountLookupRequest(Set<UUID> userIds, String query, boolean activeOnly) {
}
