package janus.common.security.token;

import jakarta.servlet.http.HttpServletRequest;
import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import java.util.List;
import java.util.stream.Stream;

public final class PublicApiEndpoints implements RequestMatcher {

    private final List<RequestMatcher> endpoints;

    public PublicApiEndpoints(List<String> paths) {
        this(paths, List.of());
    }

    public PublicApiEndpoints(List<String> postPaths, List<String> getPaths) {
        try {
            endpoints = Stream.concat(
                    postPaths.stream().<RequestMatcher>map(path ->
                            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, path)),
                    getPaths.stream().<RequestMatcher>map(path ->
                            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, path)))
                    .toList();
        } catch (IllegalArgumentException ex) {
            throw new InvalidConfigurationException("Public API paths must be valid request patterns");
        }
    }

    @Override
    public boolean matches(@NonNull HttpServletRequest request) {
        return endpoints.stream().anyMatch(endpoint -> endpoint.matches(request));
    }
}
