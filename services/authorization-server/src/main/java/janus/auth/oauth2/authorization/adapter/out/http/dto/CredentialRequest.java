package janus.auth.oauth2.authorization.adapter.out.http.dto;

import java.util.UUID;

public record CredentialRequest(UUID tenantId, String email, String password) {}
