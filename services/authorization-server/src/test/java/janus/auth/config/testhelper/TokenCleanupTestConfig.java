package janus.auth.config.testhelper;

import janus.auth.config.TokenCleanupProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TokenCleanupProperties.class)
@EnableScheduling
public class TokenCleanupTestConfig {
}
