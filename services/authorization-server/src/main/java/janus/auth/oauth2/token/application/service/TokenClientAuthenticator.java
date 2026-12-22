package janus.auth.oauth2.token.application.service;

import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.domain.type.ClientAuthenticationMethod;
import janus.auth.oauth2.client.domain.type.ClientType;
import janus.auth.oauth2.token.domain.exception.TokenError;
import janus.auth.oauth2.token.domain.exception.TokenException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
@RequiredArgsConstructor
public class TokenClientAuthenticator {

    private final RegisteredClientRepository clientRepository;
    private final PasswordEncoder passwordEncoder;

    @SuppressWarnings("java:S1301") // todo: remove when we cover 3+ cases
    RegisteredClient authenticate(String clientId, String clientSecret, ClientAuthenticationMethod method) {
        RegisteredClient client = clientRepository.findByClientId(clientId)
                .orElseThrow(() -> new TokenException(TokenError.INVALID_CLIENT, "Invalid client credentials"));
        if (client.getAuthenticationMethod() != method) {
            throw new TokenException(TokenError.INVALID_CLIENT, "Invalid client credentials");
        }

        switch (method) {
            case NONE -> {
                if (client.getType() != ClientType.PUBLIC || clientSecret != null) {
                    throw new TokenException(TokenError.INVALID_CLIENT, "Invalid client credentials");
                }
            }
            case CLIENT_SECRET_BASIC -> {
                if (clientSecret == null || client.getClientSecretHash() == null
                        || (client.getClientSecretExpiresAt() != null
                            && !client.getClientSecretExpiresAt().isAfter(Instant.now()))
                        || !passwordEncoder.matches(clientSecret, client.getClientSecretHash())) {
                    throw new TokenException(TokenError.INVALID_CLIENT, "Invalid client credentials");
                }
            }
        }
        if (!client.isActive()) {
            throw new TokenException(TokenError.UNAUTHORIZED_CLIENT, "Client is not active");
        }
        return client;
    }
}
