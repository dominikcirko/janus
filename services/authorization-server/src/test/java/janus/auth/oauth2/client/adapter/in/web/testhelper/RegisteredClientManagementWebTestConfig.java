package janus.auth.oauth2.client.adapter.in.web.testhelper;

import janus.auth.oauth2.client.adapter.in.web.RegisteredClientExceptionHandler;
import janus.auth.oauth2.client.adapter.in.web.mapper.RegisteredClientWebMapperImpl;
import janus.common.config.web.ApiVersioningConfig;
import janus.common.config.web.ExceptionHandlingConfig;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;

@TestConfiguration(proxyBeanMethods = false)
@Import({ApiVersioningConfig.class, ExceptionHandlingConfig.class,
        RegisteredClientWebMapperImpl.class, RegisteredClientExceptionHandler.class})
public class RegisteredClientManagementWebTestConfig {
}
