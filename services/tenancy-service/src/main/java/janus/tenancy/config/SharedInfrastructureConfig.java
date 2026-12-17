package janus.tenancy.config;

import janus.common.config.web.ApiVersioningConfig;
import janus.common.config.web.ExceptionHandlingConfig;
import janus.common.config.persistence.JpaAuditingConfig;
import janus.common.config.security.TokenVerifierConfig;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({ApiVersioningConfig.class, ExceptionHandlingConfig.class, JpaAuditingConfig.class,
        TokenVerifierConfig.class})
public class SharedInfrastructureConfig {
}
