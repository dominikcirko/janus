package janus.tenancy.tenant.adapter.out.cache.testhelper;

import janus.tenancy.tenant.adapter.out.cache.RedisTenantIssuerCacheInvalidator;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;

@TestConfiguration(proxyBeanMethods = false)
@EnableTransactionManagement
@Import(RedisTenantIssuerCacheInvalidator.class)
public class RedisTenantIssuerCacheInvalidatorTestConfig {

    @Bean
    private PlatformTransactionManager transactionManager(DataSource dataSource) {
        return new JdbcTransactionManager(dataSource);
    }

    @Bean
    private TransactionTemplate transactionTemplate(PlatformTransactionManager transactionManager) {
        return new TransactionTemplate(transactionManager);
    }
}
