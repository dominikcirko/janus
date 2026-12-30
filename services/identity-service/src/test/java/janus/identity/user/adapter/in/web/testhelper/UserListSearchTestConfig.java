package janus.identity.user.adapter.in.web.testhelper;

import janus.common.config.web.ApiVersioningConfig;
import janus.common.config.web.ExceptionHandlingConfig;
import janus.identity.user.adapter.in.web.mapper.UserWebMapperImpl;
import janus.identity.user.application.mapper.UserMapperImpl;
import janus.identity.user.application.service.testhelper.UserServiceSecurityTestConfig;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

@TestConfiguration(proxyBeanMethods = false)
@Import({ApiVersioningConfig.class, ExceptionHandlingConfig.class, UserServiceSecurityTestConfig.class,
        UserMapperImpl.class, UserWebMapperImpl.class})
public class UserListSearchTestConfig {
}
