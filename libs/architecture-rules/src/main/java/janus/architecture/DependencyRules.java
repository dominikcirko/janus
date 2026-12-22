package janus.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import java.util.Set;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

public final class DependencyRules {

    private static final Set<String> SERVICE_PACKAGES = Set.of(
            "janus.auth", "janus.identity", "janus.tenancy", "janus.logging");

    @ArchTest
    public static final ArchRule NO_FEATURE_CYCLES = slices().matching("janus.(*).(*)..")
            .should().beFreeOfCycles();

    @ArchTest
    public static final ArchRule SERVICE_AND_LIBRARY_BOUNDARIES = classes()
            .should(new ArchCondition<>("not depend on another deployed service") {
                @Override
                public void check(JavaClass type, ConditionEvents events) {
                    for (var dependency : type.getDirectDependenciesFromSelf()) {
                        String targetPackage = dependency.getTargetClass().getPackageName();
                        for (String service : SERVICE_PACKAGES) {
                            if (belongsTo(targetPackage, service) && !belongsTo(type.getPackageName(), service)) {
                                events.add(SimpleConditionEvent.violated(dependency, dependency.getDescription()));
                            }
                        }
                    }
                }
            });

    @ArchTest
    public static final ArchRule NO_TEST_SUPPORT_IN_PRODUCTION = noClasses()
            .should().dependOnClassesThat().resideInAPackage("janus.testsupport..");

    private static boolean belongsTo(String packageName, String root) {
        return packageName.equals(root) || packageName.startsWith(root + ".");
    }

    private DependencyRules() {
    }
}
