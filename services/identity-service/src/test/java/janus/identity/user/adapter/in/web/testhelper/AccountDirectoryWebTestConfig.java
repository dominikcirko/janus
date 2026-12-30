package janus.identity.user.adapter.in.web.testhelper;

import janus.common.config.security.TokenVerifierProperties;
import janus.common.config.web.ExceptionHandlingConfig;
import janus.identity.config.AccountDirectoryConfig;
import janus.identity.user.adapter.in.web.mapper.UserWebMapperImpl;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

@TestConfiguration(proxyBeanMethods = false)
@EnableConfigurationProperties(TokenVerifierProperties.class)
@Import({AccountDirectoryConfig.class, ExceptionHandlingConfig.class, UserWebMapperImpl.class})
public class AccountDirectoryWebTestConfig {
}
