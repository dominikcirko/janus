package janus.identity.user.adapter.in.web.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.security.MessageDigest;

import static java.nio.charset.StandardCharsets.UTF_8;

public final class InternalCredentialAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final byte[] serviceToken;

    public InternalCredentialAuthenticationFilter(String serviceToken) {
        this.serviceToken = serviceToken.strip().getBytes(UTF_8);
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request, @NonNull HttpServletResponse response,
                                    @NonNull FilterChain filterChain) throws ServletException, IOException {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        var headers = request.getHeaders(HttpHeaders.AUTHORIZATION);
        if (!headers.hasMoreElements() || !hasValidServiceToken(headers.nextElement()) || headers.hasMoreElements()) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            return;
        }

        filterChain.doFilter(request, response);
    }

    private boolean hasValidServiceToken(String authorizationHeader) {
        if (serviceToken.length == 0 ||
                !authorizationHeader.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return false;
        }

        byte[] presentedToken = authorizationHeader.substring(BEARER_PREFIX.length()).stripLeading().getBytes(UTF_8);
        return MessageDigest.isEqual(serviceToken, presentedToken);
    }
}
