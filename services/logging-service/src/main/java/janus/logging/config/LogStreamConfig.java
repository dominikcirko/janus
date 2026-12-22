package janus.logging.config;

import janus.logging.log.application.service.LogStream;
import janus.logging.properties.LogStreamProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(LogStreamProperties.class)
public class LogStreamConfig {

    @Bean
    private LogStream logStream(LogStreamProperties properties) {
        return new LogStream(properties.bufferCapacity());
    }
}
