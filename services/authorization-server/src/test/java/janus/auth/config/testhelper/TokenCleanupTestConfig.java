package janus.auth.config.testhelper;

import janus.auth.properties.TokenCleanupProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.scheduling.annotation.EnableScheduling;

@TestConfiguration(proxyBeanMethods = false)
@EnableConfigurationProperties(TokenCleanupProperties.class)
@EnableScheduling
public class TokenCleanupTestConfig {
}
