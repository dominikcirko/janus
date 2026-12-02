package janus.auth.oauth2.authorization.application.service;

import janus.auth.oauth2.authorization.application.mapper.AuthorizationMapper;
import janus.auth.oauth2.authorization.application.port.out.AuthorizationCodeRepository;
import janus.auth.oauth2.authorization.application.port.out.UserCredentialVerifier;
import janus.auth.oauth2.authorization.application.port.usecase.AuthorizationUseCase;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationCodeGrant;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationInput;
import janus.auth.oauth2.authorization.application.port.usecase.model.AuthorizationOutput;
import janus.auth.oauth2.authorization.application.port.usecase.model.PendingAuthorization;
import janus.auth.oauth2.authorization.domain.exception.AuthorizationError;
import janus.auth.oauth2.authorization.domain.exception.AuthorizationException;
import janus.auth.oauth2.client.application.port.out.RegisteredClientRepository;
import janus.auth.oauth2.client.application.port.usecase.model.RegisteredClient;
import janus.auth.oauth2.client.application.service.ClientTenantResolver;
import janus.auth.oauth2.common.RedirectUriParameters;
import janus.auth.oauth2.common.type.CodeChallengeMethod;
import janus.auth.oauth2.common.type.ResponseType;
import janus.common.TenantContext;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import janus.common.exceptionhandler.exception.InvalidRequestException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionException;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AuthorizationService implements AuthorizationUseCase {

    private final RegisteredClientRepository clientRepository;
    private final ClientTenantResolver clientTenantResolver;
    private final UserCredentialVerifier userCredentialVerifier;
    private final AuthorizationCodeRepository authorizationCodeRepository;
    private final AuthorizationMapper authorizationMapper;
    private final UserScopeValidator userScopeValidator;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final Duration AUTHORIZATION_CODE_LIFETIME = Duration.ofMinutes(5);

    /**
     * Enforces the space-delimited OAuth scope-token syntax.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-3.3">RFC 6749, Section 3.3</a>
     */
    private static final Pattern OAUTH_SCOPE_PATTERN = Pattern.compile(
            "[\\x21\\x23-\\x5B\\x5D-\\x7E]+(?: [\\x21\\x23-\\x5B\\x5D-\\x7E]+)*"
    );

    /**
     * Enforces the 43-character Base64URL representation produced by S256.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc7636#section-4.2">RFC 7636, Section 4.2</a>
     */
    private static final Pattern S256_CODE_CHALLENGE_PATTERN = Pattern.compile("[A-Za-z0-9_-]{43}");

    /**
     * Validates an authorization-code request before authenticating the resource owner.
     * Client status is a Janus lifecycle policy; OAuth defines its rejection as
     * {@code unauthorized_client}.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-4.1.1">RFC 6749, Section 4.1.1</a>
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-4.1.2.1">RFC 6749, Section 4.1.2.1</a>
     */
    @Override
    public PendingAuthorization authorize(AuthorizationInput input) {
        if (input == null) {
            throw new AuthorizationException(AuthorizationError.INVALID_REQUEST, "Authorization request is required");
        }

        UUID tenantId;
        try {
            tenantId = clientTenantResolver.resolveClientTenant(input.clientId());
        } catch (InvalidRequestException ex) {
            throw new AuthorizationException(AuthorizationError.INVALID_REQUEST, ex.getMessage());
        }

        return TenantContext.callWithTenant(tenantId, () -> authorizeForTenant(input));
    }

    @Override
    public Optional<UUID> verifyUser(PendingAuthorization pendingAuthorization, String email, String password) {
        return userCredentialVerifier.verify(pendingAuthorization.tenantId(), email, password);
    }

    @Override
    public AuthorizationOutput completeAuthorization(UUID attemptId, PendingAuthorization pendingAuthorization,
                                                     UUID userId, boolean approved) {
        if (userId == null) {
            throw new InvalidRequestException("An authenticated user is required for consent");
        }
        if (!approved) {
            throw new AuthorizationException(AuthorizationError.ACCESS_DENIED, "The user denied access",
                    pendingAuthorization.redirectUri(), pendingAuthorization.state());
        }

        try {
            if (userScopeValidator.exceedsAllowedScopes(pendingAuthorization.tenantId(), userId,
                    pendingAuthorization.requestedScopes())) {
                throw new AuthorizationException(AuthorizationError.INVALID_SCOPE,
                        "Requested scopes exceed the user's permissions",
                        pendingAuthorization.redirectUri(), pendingAuthorization.state());
            }
        } catch (InvalidRequestException ex) {
            throw new AuthorizationException(AuthorizationError.INVALID_REQUEST, ex.getMessage(),
                    pendingAuthorization.redirectUri(), pendingAuthorization.state());
        }

        byte[] randomCode = new byte[32];
        SECURE_RANDOM.nextBytes(randomCode);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(randomCode);
        String codeHash;
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            codeHash = HexFormat.of().formatHex(digest.digest(code.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException ex) {
            throw new InvalidConfigurationException("SHA-256 is required to store authorization codes");
        }

        var grant = new AuthorizationCodeGrant(
                attemptId,
                codeHash,
                userId,
                pendingAuthorization.clientId(),
                pendingAuthorization.redirectUri(),
                pendingAuthorization.requestedScopes(),
                pendingAuthorization.codeChallenge(),
                pendingAuthorization.codeChallengeMethod(),
                Instant.now().plus(AUTHORIZATION_CODE_LIFETIME)
        );
        try {
            return TenantContext.callWithTenant(pendingAuthorization.tenantId(), () -> {
                authorizationCodeRepository.save(grant);
                return authorizationMapper.toOutput(pendingAuthorization, code);
            });
        } catch (DataAccessException | TransactionException ex) {
            throw new AuthorizationException(AuthorizationError.SERVER_ERROR, "Could not issue an authorization code",
                    pendingAuthorization.redirectUri(), pendingAuthorization.state());
        }
    }

    private PendingAuthorization authorizeForTenant(AuthorizationInput input) {
        RegisteredClient client = clientRepository.findByClientId(input.clientId()).orElseThrow(
                () -> new AuthorizationException(AuthorizationError.INVALID_REQUEST, "Invalid client_id")
        );

        URI validatedRedirectUri = validateRedirectUri(input, client);

        if (!client.isActive()) {
            throw new AuthorizationException(
                    AuthorizationError.UNAUTHORIZED_CLIENT,
                    "Client is not active",
                    validatedRedirectUri,
                    input.state()
            );
        }

        validateResponseType(input, client, validatedRedirectUri);
        validateCodeChallenge(input, validatedRedirectUri);
        Set<String> scopes = parseAndValidateScopes(input, client, validatedRedirectUri);

        return new PendingAuthorization(
                TenantContext.currentTenantId(),
                client.getClientId(),
                validatedRedirectUri,
                scopes,
                input.codeChallenge(),
                CodeChallengeMethod.S256,
                input.state()
        );
    }

    /**
     * Requires a redirect URI under Janus policy and matches it exactly against a
     * registered URI. Invalid client or redirect data must not be used for a redirect.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-3.1.2.3">RFC 6749, Section 3.1.2.3</a>
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-4.1.2.1">RFC 6749, Section 4.1.2.1</a>
     */
    private URI validateRedirectUri(AuthorizationInput input, RegisteredClient client) {
        if(input.redirectUri() == null || input.redirectUri().isBlank()){
            throw new AuthorizationException(
                    AuthorizationError.INVALID_REQUEST, "redirect_uri must not be null or blank"
            );
        }
        if(!client.hasRedirectUri(input.redirectUri())){
            throw new AuthorizationException(
                    AuthorizationError.INVALID_REQUEST, "Provided redirect_uri is not registered"
            );
        }
        var redirectUri = URI.create(input.redirectUri());
        if (RedirectUriParameters.containsResponseParameter(redirectUri)) {
            throw new AuthorizationException(AuthorizationError.INVALID_REQUEST,
                    "redirect_uri must not contain reserved OAuth response parameters");
        }
        return redirectUri;
    }

    /**
     * Requires {@code response_type=code} and verifies that the client may use it.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-4.1.1">RFC 6749, Section 4.1.1</a>
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-4.1.2.1">RFC 6749, Section 4.1.2.1</a>
     */
    private void validateResponseType(AuthorizationInput input, RegisteredClient client,
                                      URI validatedRedirectUri) {
        if (input.responseType() == null || input.responseType().isBlank()) {
            throw new AuthorizationException(
                    AuthorizationError.INVALID_REQUEST,
                    "response_type is required",
                    validatedRedirectUri,
                    input.state()
            );
        }

        if(!Objects.equals(input.responseType(), ResponseType.CODE.value())){
            throw new AuthorizationException(
                    AuthorizationError.UNSUPPORTED_RESPONSE_TYPE,
                    "Response type must be 'code'",
                    validatedRedirectUri,
                    input.state()
            );
        }

        if (!client.supportsResponseType(ResponseType.CODE)) {
            throw new AuthorizationException(
                    AuthorizationError.UNAUTHORIZED_CLIENT,
                    "Client is not authorized to use the 'code' response type",
                    validatedRedirectUri,
                    input.state()
            );
        }
    }

    /**
     * Validates scope syntax and limits the request to scopes registered for the client.
     * Because Janus has no default-scope policy, an omitted scope is rejected.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-3.3">RFC 6749, Section 3.3</a>
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-4.1.2.1">RFC 6749, Section 4.1.2.1</a>
     */
    private Set<String> parseAndValidateScopes(AuthorizationInput input, RegisteredClient client,
                                               URI validatedRedirectUri) {
        if(input.scope() == null ||input.scope().isBlank()){
            throw new AuthorizationException(
                    AuthorizationError.INVALID_SCOPE,
                    "Requested scope must not be blank",
                    validatedRedirectUri, input.state()
            );
        }

        if (!OAUTH_SCOPE_PATTERN.matcher(input.scope()).matches()) {
            throw new AuthorizationException(
                    AuthorizationError.INVALID_SCOPE,
                    "Scope must contain valid values separated by single spaces",
                    validatedRedirectUri,
                    input.state()
            );
        }

        var requestedScopes = Arrays.stream(input.scope().split(" "))
                .collect(Collectors.toSet());

        if(!client.getScopes().containsAll(requestedScopes)){
            throw new AuthorizationException(
                    AuthorizationError.INVALID_SCOPE,
                    "One or more requested scopes are invalid",
                    validatedRedirectUri, input.state()
            );
        }


        return requestedScopes;
    }

    /**
     * Requires a valid PKCE challenge and the S256 transformation method. Janus does
     * not accept {@code plain} because it exposes the verifier in the authorization request.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc7636#section-4.2">RFC 7636, Section 4.2</a>
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc7636#section-4.3">RFC 7636, Section 4.3</a>
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc7636#section-4.4.1">RFC 7636, Section 4.4.1</a>
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc9700#section-2.1.1">RFC 9700, Section 2.1.1</a>
     */
    private void validateCodeChallenge(AuthorizationInput input, URI validatedRedirectUri){
        if (input.codeChallenge() == null
                || input.codeChallenge().isBlank()
                || !S256_CODE_CHALLENGE_PATTERN.matcher(input.codeChallenge()).matches()) {
            throw new AuthorizationException(
                    AuthorizationError.INVALID_REQUEST,
                    "code_challenge must be a valid S256 challenge",
                    validatedRedirectUri,
                    input.state()
            );
        }

        if (!Objects.equals(input.codeChallengeMethod(), CodeChallengeMethod.S256.value())) {
            throw new AuthorizationException(
                    AuthorizationError.INVALID_REQUEST,
                    "code_challenge_method must be 'S256'",
                    validatedRedirectUri,
                    input.state()
            );
        }
    }

}
