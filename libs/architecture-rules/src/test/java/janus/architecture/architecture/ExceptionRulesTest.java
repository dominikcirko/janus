package janus.architecture.architecture;

import com.tngtech.archunit.core.importer.ClassFileImporter;
import janus.architecture.ExceptionRules;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExceptionRulesTest {

    @Test
    void testWhenCompilerAddsSwitchFailure_thenAllowGeneratedException() {
        var classes = new ClassFileImporter().importClasses(ExhaustiveSwitch.class);

        assertDoesNotThrow(() -> ExceptionRules.ONLY_CONSTRUCT_JANUS_EXCEPTIONS.check(classes));
    }

    @Test
    void testWhenCodeConstructsNonJanusException_thenReportViolation() {
        var classes = new ClassFileImporter().importClasses(ExplicitFailure.class);

        var result = ExceptionRules.ONLY_CONSTRUCT_JANUS_EXCEPTIONS.evaluate(classes);

        assertAll(
                () -> assertTrue(result.hasViolation()),
                () -> assertTrue(result.getFailureReport().toString().contains(IllegalStateException.class.getName())));
    }

    private static final class ExhaustiveSwitch {

        String describe(Thread.State state) {
            return switch (state) {
                case NEW -> "new";
                case RUNNABLE -> "runnable";
                case BLOCKED -> "blocked";
                case WAITING -> "waiting";
                case TIMED_WAITING -> "timed waiting";
                case TERMINATED -> "terminated";
            };
        }
    }

    private static final class ExplicitFailure {

        void fail() {
            throw new IllegalStateException("Failure outside the Janus hierarchy");
        }
    }
}
