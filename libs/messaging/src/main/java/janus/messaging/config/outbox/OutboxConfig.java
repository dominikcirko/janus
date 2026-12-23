package janus.messaging.config.outbox;

import janus.messaging.outbox.JdbcOutboxRepository;
import janus.messaging.outbox.OutboxMessagePublisher;
import janus.messaging.outbox.OutboxRelay;
import janus.messaging.outbox.OutboxRepository;
import janus.messaging.properties.OutboxProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import javax.sql.DataSource;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(OutboxProperties.class)
@EnableScheduling
public class OutboxConfig {

    private static final int RELAY_THREADS = 1;

    @Bean
    private OutboxRepository outboxRepository(DataSource dataSource) {
        return new JdbcOutboxRepository(dataSource);
    }

    @Bean
    private OutboxRelay outboxRelay(OutboxRepository repository, OutboxMessagePublisher publisher,
                                   OutboxProperties properties) {
        return new OutboxRelay(repository, publisher, properties);
    }

    @Bean(defaultCandidate = false)
    private ThreadPoolTaskScheduler outboxTaskScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(RELAY_THREADS);
        scheduler.setThreadNamePrefix("outbox-relay-");
        return scheduler;
    }
}
