package janus.common.security.token;

import jakarta.servlet.http.HttpServletRequest;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import java.util.List;

public final class PublicApiEndpoints implements RequestMatcher {

    private final List<RequestMatcher> endpoints;

    public PublicApiEndpoints(List<String> paths) {
        try {
            endpoints = paths.stream()
                    .<RequestMatcher>map(path -> PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, path))
                    .toList();
        } catch (IllegalArgumentException ex) {
            throw new InvalidConfigurationException("Public POST paths must be valid request patterns");
        }
    }

    @Override
    public boolean matches(@NonNull HttpServletRequest request) {
        return endpoints.stream().anyMatch(endpoint -> endpoint.matches(request));
    }
}
