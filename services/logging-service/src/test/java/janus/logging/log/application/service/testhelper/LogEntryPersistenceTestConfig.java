package janus.logging.log.application.service.testhelper;

import janus.logging.log.application.service.LogStream;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

@TestConfiguration(proxyBeanMethods = false)
public class LogEntryPersistenceTestConfig {

    private static final String POSTGRES_IMAGE = "postgres:18.4-alpine";
    private static final int BUFFER_CAPACITY = 8;

    @Bean
    @ServiceConnection
    private PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse(POSTGRES_IMAGE));
    }

    @Bean
    private LogStream logStream() {
        return new LogStream(BUFFER_CAPACITY);
    }
}
