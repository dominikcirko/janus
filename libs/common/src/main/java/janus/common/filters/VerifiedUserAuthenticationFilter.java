package janus.common.filters;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import janus.common.security.token.UserAuthorityResolver;
import janus.common.security.token.VerifiedAccessToken;
import janus.common.security.token.exception.InvalidAccessTokenException;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.preauth.PreAuthenticatedAuthenticationToken;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

import java.io.IOException;
import java.util.ArrayList;
import java.util.UUID;

/**
 * Populates Spring Security's authentication object with the verified caller's
 * identity, roles and scopes, and places it in the security context.
 * This allows Spring Security to check the caller's identity and roles at method level.
 */
@RequiredArgsConstructor
public final class VerifiedUserAuthenticationFilter extends OncePerRequestFilter {

    private final UserAuthorityResolver userAuthorityResolver;
    private final HandlerExceptionResolver exceptionResolver;
    private final SecurityContextRepository securityContextRepository;

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        try {
            Object attribute = request.getAttribute(AccessTokenAuthenticationFilter.VERIFIED_ACCESS_TOKEN_ATTRIBUTE);
            if (!(attribute instanceof VerifiedAccessToken verifiedToken)) {
                throw new InvalidConfigurationException(
                        "VerifiedUserAuthenticationFilter requires a verified access token");
            }

            UUID userId = parseUserId(verifiedToken.subject());

            var authorities = new ArrayList<GrantedAuthority>();
            verifiedToken.scopes().forEach(scope -> authorities.add(new SimpleGrantedAuthority("SCOPE_" + scope)));
            authorities.addAll(userAuthorityResolver.resolve(verifiedToken, userId));
            var authentication = new PreAuthenticatedAuthenticationToken(userId, null, authorities);
            authentication.setDetails(verifiedToken);
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            securityContextRepository.saveContext(context, request, response);
        } catch (RuntimeException ex) {
            if (ex instanceof InvalidAccessTokenException) {
                response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            }
            if (exceptionResolver.resolveException(request, response, null, ex) == null) {
                throw ex;
            }
            return;
        }

        filterChain.doFilter(request, response);
    }

    private static UUID parseUserId(String subject) {
        try {
            return UUID.fromString(subject);
        } catch (IllegalArgumentException ex) {
            throw new InvalidAccessTokenException("Access token subject must be a user UUID", ex);
        }
    }
}
