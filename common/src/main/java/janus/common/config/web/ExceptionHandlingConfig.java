package janus.common.config.web;

import janus.common.exceptionhandler.GlobalExceptionHandler;
import janus.common.exceptionhandler.MethodSecurityExceptionHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

@Configuration(proxyBeanMethods = false)
@Import({GlobalExceptionHandler.class, MethodSecurityExceptionHandler.class})
public class ExceptionHandlingConfig {
}
