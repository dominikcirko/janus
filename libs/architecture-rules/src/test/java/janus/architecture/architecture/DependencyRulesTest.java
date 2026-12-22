package janus.architecture.architecture;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import janus.architecturefixtures.orders.Order;
import janus.architecturefixtures.orders.dto.OrderResponse;
import janus.architecturefixtures.payments.Payment;
import janus.architecture.DependencyRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DependencyRulesTest {

    @Test
    void testWhenFeatureUsesItsOwnDto_thenAllowInternalDependencies() {
        var classes = new ClassFileImporter().importClasses(Order.class, OrderResponse.class);

        assertDoesNotThrow(() -> DependencyRules.NO_FEATURE_CYCLES.check(classes));
    }

    @Test
    void testWhenFeaturesDependOnEachOther_thenReportCycle() {
        var classes = new ClassFileImporter().importClasses(Order.class, OrderResponse.class, Payment.class);

        var result = DependencyRules.NO_FEATURE_CYCLES.evaluate(classes);

        assertAll(
                () -> assertTrue(result.hasViolation()),
                () -> assertTrue(result.getFailureReport().toString().contains("architecturefixtures - orders")),
                () -> assertTrue(result.getFailureReport().toString().contains("architecturefixtures - payments")));
    }
}
