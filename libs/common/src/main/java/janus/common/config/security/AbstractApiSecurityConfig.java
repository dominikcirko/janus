package janus.common.config.security;

import jakarta.servlet.DispatcherType;
import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.filters.VerifiedUserAuthenticationFilter;
import janus.common.security.authorization.ScopeAccess;
import janus.common.security.token.UserAuthorityResolver;
import janus.common.security.token.PublicApiEndpoints;
import janus.common.security.token.exception.InvalidAccessTokenException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.web.servlet.DelegatingFilterProxyRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.web.servlet.HandlerExceptionResolver;

public abstract class AbstractApiSecurityConfig {

    @Bean
    protected ScopeAccess scopeAccess() {
        return new ScopeAccess();
    }

    @Bean
    protected SecurityContextRepository apiSecurityContextRepository() {
        return new RequestAttributeSecurityContextRepository();
    }

    @Bean
    protected DelegatingFilterProxyRegistrationBean apiSecurityFilterRegistration(TokenVerifierProperties properties) {
        var registration = new DelegatingFilterProxyRegistrationBean("springSecurityFilterChain");
        registration.setUrlPatterns(properties.protectedPaths());
        registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ASYNC, DispatcherType.ERROR);
        // Token verification (0) and tenant binding (1) must run before Spring Security.
        registration.setOrder(2);
        return registration;
    }

    @Bean
    @SuppressWarnings("java:S4502")
    protected SecurityFilterChain apiSecurityFilterChain(
            HttpSecurity http,
            UserAuthorityResolver userAuthorityResolver,
            @Qualifier("apiSecurityContextRepository") SecurityContextRepository securityContextRepository,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver,
            TokenVerifierProperties properties) {
        var publicEndpoints = new PublicApiEndpoints(properties.publicPostPaths(), properties.publicGetPaths());
        return http
                .securityMatcher(request -> !publicEndpoints.matches(request))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .securityContext(context -> context.securityContextRepository(securityContextRepository))
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .addFilterBefore(new VerifiedUserAuthenticationFilter(userAuthorityResolver, exceptionResolver,
                                securityContextRepository),
                        AnonymousAuthenticationFilter.class)
                .authorizeHttpRequests(authorize -> authorize.anyRequest().authenticated())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint((request, response, _) -> {
                            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
                            exceptionResolver.resolveException(request, response, null,
                                    new InvalidAccessTokenException("Bearer access token is required"));
                        })
                        .accessDeniedHandler((request, response, _) ->
                                exceptionResolver.resolveException(request, response, null,
                                        new ForbiddenException("Access denied"))))
                .build();
    }
}
