package janus.messaging.outbox.testhelper;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import janus.messaging.outbox.JdbcOutboxRepository;
import janus.messaging.outbox.OutboxRepository;
import liquibase.integration.spring.SpringLiquibase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import javax.sql.DataSource;
import java.util.Map;
import java.util.Properties;

@TestConfiguration(proxyBeanMethods = false)
public class OutboxPersistenceTestConfig {

    private static final String POSTGRES_IMAGE = "postgres:18.4-alpine";
    private static final String CHANGELOG = "classpath:db/changelog/common/outbox.xml";
    private static final String DATABASE_OPTIONS = "-c statement_timeout=10000 -c lock_timeout=5000";
    private static final String FIXTURE_PACKAGE = OutboxTransactionEntity.class.getPackageName();

    @Bean(initMethod = "start", destroyMethod = "stop")
    private PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse(POSTGRES_IMAGE));
    }

    @Bean
    private DataSource dataSource(PostgreSQLContainer postgres) {
        var source = new DriverManagerDataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        var properties = new Properties();
        properties.setProperty("options", DATABASE_OPTIONS);
        source.setConnectionProperties(properties);
        return source;
    }

    @Bean
    private SpringLiquibase liquibase(DataSource dataSource) {
        var liquibase = new SpringLiquibase();
        liquibase.setDataSource(dataSource);
        liquibase.setChangeLog(CHANGELOG);
        return liquibase;
    }

    @Bean
    @DependsOn("liquibase")
    private LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(dataSource);
        factory.setPackagesToScan(FIXTURE_PACKAGE);
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create-drop"));
        return factory;
    }

    @Bean
    private EntityManager entityManager(EntityManagerFactory factory) {
        return SharedEntityManagerCreator.createSharedEntityManager(factory);
    }

    @Bean
    private PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
        return new JpaTransactionManager(factory);
    }

    @Bean
    private OutboxRepository outboxRepository(DataSource dataSource) {
        return new JdbcOutboxRepository(dataSource);
    }

    @Bean
    private JdbcClient jdbcClient(DataSource dataSource) {
        return JdbcClient.create(dataSource);
    }
}
