package janus.auth.onboarding.adapter.out.http.dto;

import java.util.UUID;

public record OrganizationOwnerRegistrationRequest(UUID requestId, UUID tenantId, String email,
        String password, String displayName) {
}
