package janus.auth.oauth2.authorization.adapter.out.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import janus.auth.oauth2.common.type.CodeChallengeMethod;
import janus.common.AbstractMappedIdEntity;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.SuperBuilder;
import org.hibernate.annotations.TenantId;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "authorization_code")
@SuperBuilder
@Getter
@NoArgsConstructor
public class AuthorizationCodeEntity extends AbstractMappedIdEntity {

    @TenantId
    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "code_hash", nullable = false, unique = true, length = 64)
    private String codeHash;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "client_id", nullable = false)
    private String clientId;

    @Column(name = "redirect_uri", nullable = false, columnDefinition = "TEXT")
    private String redirectUri;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String scope;

    @Column(name = "code_challenge", nullable = false, length = 43)
    private String codeChallenge;

    @Enumerated(EnumType.STRING)
    @Column(name = "code_challenge_method", nullable = false, length = 16)
    private CodeChallengeMethod codeChallengeMethod;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "consumed_at")
    private Instant consumedAt;
}
