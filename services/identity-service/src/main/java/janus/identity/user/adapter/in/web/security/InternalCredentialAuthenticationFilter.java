package janus.identity.user.adapter.in.web.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import janus.common.security.token.ServiceTokenAuthenticator;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

public final class InternalCredentialAuthenticationFilter extends OncePerRequestFilter {

    private final ServiceTokenAuthenticator authenticator;

    public InternalCredentialAuthenticationFilter(String serviceToken) {
        this.authenticator = new ServiceTokenAuthenticator(serviceToken);
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        var headers = request.getHeaders(HttpHeaders.AUTHORIZATION);
        if (!headers.hasMoreElements() || !authenticator.isAuthenticated(headers.nextElement())
                || headers.hasMoreElements()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            return;
        }

        filterChain.doFilter(request, response);
    }
}
