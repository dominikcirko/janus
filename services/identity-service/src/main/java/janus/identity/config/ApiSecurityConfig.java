package janus.identity.config;

import janus.common.config.TokenVerifierProperties;
import janus.common.exceptionhandler.exception.ForbiddenException;
import janus.common.security.token.exception.InvalidAccessTokenException;
import janus.identity.user.adapter.in.web.security.TenantRoleAuthenticationFilter;
import janus.identity.user.application.port.out.TenantRoleLookup;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.web.servlet.DelegatingFilterProxyRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
@EnableMethodSecurity
public class ApiSecurityConfig {

    @Bean
    private DelegatingFilterProxyRegistrationBean apiSecurityFilterRegistration(TokenVerifierProperties properties) {
        var registration = new DelegatingFilterProxyRegistrationBean("springSecurityFilterChain");
        registration.setUrlPatterns(properties.protectedPaths());
        // existing servlet filters verify the token (0) and bind its tenant (1) first.
        registration.setOrder(2);
        return registration;
    }

    @Bean
    private SecurityFilterChain apiSecurityFilterChain(
            HttpSecurity http,
            TenantRoleLookup tenantRoleLookup,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
        return http
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .addFilterBefore(new TenantRoleAuthenticationFilter(tenantRoleLookup, exceptionResolver),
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
