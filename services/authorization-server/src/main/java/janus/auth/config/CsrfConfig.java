package janus.auth.config;

import janus.auth.oauth2.authorization.adapter.in.web.AuthorizationConsentController;
import janus.auth.oauth2.authorization.adapter.in.web.AuthorizationController;
import janus.auth.oauth2.authorization.adapter.in.web.AuthorizationLoginController;
import janus.auth.oauth2.authorization.adapter.in.web.AuthorizationLogoutController;
import janus.common.exceptionhandler.exception.ForbiddenException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Configuration(proxyBeanMethods = false)
public class CsrfConfig {

    @Bean
    private HttpSessionCsrfTokenRepository authorizationCsrfTokenRepository() {
        return new HttpSessionCsrfTokenRepository();
    }

    @Bean
    private CsrfAuthenticationStrategy authorizationCsrfAuthenticationStrategy(
            HttpSessionCsrfTokenRepository repository) {
        return new CsrfAuthenticationStrategy(repository);
    }

    /**
     * Protects cookie-backed login, consent and logout against forged requests.
     *
     * @see <a href="https://datatracker.ietf.org/doc/html/rfc6749#section-10.12">RFC 6749, Section 10.12</a>
     */
    @Bean
    private FilterRegistrationBean<CsrfFilter> authorizationCsrfFilter(
            HttpSessionCsrfTokenRepository repository,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
        var filter = new CsrfFilter(repository);
        filter.setAccessDeniedHandler((request, response, ex) -> {
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            if (exceptionResolver.resolveException(request, response, null,
                    new ForbiddenException("CSRF token is missing or invalid")) == null) {
                throw ex;
            }
        });
        var registration = new FilterRegistrationBean<>(filter);
        registration.addUrlPatterns(AuthorizationController.PATH, AuthorizationLoginController.PATH,
                AuthorizationConsentController.PATH, AuthorizationLogoutController.PATH);
        registration.setOrder(0);
        return registration;
    }
}
