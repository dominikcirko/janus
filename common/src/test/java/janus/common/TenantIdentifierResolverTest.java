package janus.common;

import janus.common.exceptionhandler.exception.InvalidConfigurationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static janus.common.security.token.testdata.AccessTokenTestDataFactory.OTHER_TENANT_ID;
import static janus.common.security.token.testdata.AccessTokenTestDataFactory.TEST_TENANT_ID;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class TenantIdentifierResolverTest {

    private static final String TENANT_CONTEXT_REQUIRED_MESSAGE =
            "Tenant context must be bound before opening a Hibernate session";

    private TenantIdentifierResolver resolver;

    @BeforeEach
    void setUp() {
        resolver = new TenantIdentifierResolver();
    }

    @Test
    void testWhenTenantBindingChanges_thenResolveCurrentTenantEveryTime() {
        TenantContext.callWithTenant(TEST_TENANT_ID, () -> {
            assertEquals(TEST_TENANT_ID, resolver.resolveCurrentTenantIdentifier());

            TenantContext.callWithTenant(OTHER_TENANT_ID, () -> {
                assertEquals(OTHER_TENANT_ID, resolver.resolveCurrentTenantIdentifier());
                return null;
            });

            assertEquals(TEST_TENANT_ID, resolver.resolveCurrentTenantIdentifier());
            return null;
        });

        assertFalse(TenantContext.isBound());
        var exception = assertThrows(InvalidConfigurationException.class, resolver::resolveCurrentTenantIdentifier);
        assertEquals(TENANT_CONTEXT_REQUIRED_MESSAGE, exception.getMessage());
    }

    @Test
    void testWhenTenantContextUnbound_thenRejectSessionTenantLookup() {
        var exception = assertThrows(InvalidConfigurationException.class, resolver::resolveCurrentTenantIdentifier);

        assertEquals(TENANT_CONTEXT_REQUIRED_MESSAGE, exception.getMessage());
    }

    @Test
    void testWhenBoundTenantNull_thenRejectWithoutUsingOuterTenant() {
        TenantContext.callWithTenant(TEST_TENANT_ID, () -> {
            var exception = assertThrows(InvalidConfigurationException.class,
                    () -> TenantContext.callWithTenant(null, resolver::resolveCurrentTenantIdentifier));

            assertEquals("Tenant context must contain a tenant ID", exception.getMessage());
            assertEquals(TEST_TENANT_ID, resolver.resolveCurrentTenantIdentifier());
            return null;
        });

        assertFalse(TenantContext.isBound());
    }

    @Test
    void testWhenHibernateReusesCurrentSession_thenRequireTenantValidation() {
        assertTrue(resolver.validateExistingCurrentSessions());
    }
}
