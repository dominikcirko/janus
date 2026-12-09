package janus.auth.oauth2.testhelper;

import janus.auth.oauth2.authorization.application.port.out.AuthorizationCodeRepository;
import janus.auth.oauth2.token.application.port.out.RefreshTokenRepository;
import janus.common.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.data.repository.config.BootstrapMode;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertFalse;

// Match the application's lazy repository initialization; DataJpaTest otherwise overrides it.
@DataJpaTest(useDefaultFilters = false, bootstrapMode = BootstrapMode.LAZY, showSql = false, properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.liquibase.change-log=classpath:db/changelog/db.changelog-master.xml"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(OAuthPersistenceTestConfig.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
public abstract class OAuthPersistenceTestSupport {

    protected static final UUID TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    protected static final UUID OTHER_TENANT_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    protected static final Instant NOW = Instant.parse("2026-12-09T12:00:00Z");
    protected static final Instant EXPIRED_AT = Instant.parse("2026-12-09T11:00:00Z");
    protected static final Instant VALID_UNTIL = Instant.parse("2026-12-09T13:00:00Z");

    @Autowired
    protected AuthorizationCodeRepository codes;
    @Autowired
    protected RefreshTokenRepository tokens;
    @Autowired
    protected JdbcClient jdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate transaction;

    @BeforeEach
    void setUpDatabase() {
        transaction = new TransactionTemplate(transactionManager);
        jdbc.sql("DELETE FROM refresh_token").update();
        jdbc.sql("DELETE FROM refresh_token_family").update();
        jdbc.sql("DELETE FROM authorization_code").update();
    }

    @AfterEach
    void verifyTenantReleased() {
        assertFalse(TenantContext.isBound());
    }

    protected <T> T inTenant(UUID tenantId, Supplier<T> work) {
        // Hibernate resolves the tenant when the transaction opens its session.
        return TenantContext.callWithTenant(tenantId, () -> transaction.execute(_ -> work.get()));
    }
}
