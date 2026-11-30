package janus.auth.registration.adapter.out.http.dto;

import java.util.Map;
import java.util.UUID;

public record RegistrationRequest(
        UUID tenantId,
        String email,
        String password,
        String displayName,
        String givenName,
        String familyName,
        String pictureUri,
        Map<String, Object> userMetadata
) {
}
