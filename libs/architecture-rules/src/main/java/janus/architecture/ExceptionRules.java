package janus.architecture;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaConstructor;
import com.tngtech.archunit.core.domain.JavaConstructorCall;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

public final class ExceptionRules {

    private static final String BASE_EXCEPTION = "janus.common.exceptionhandler.JanusBaseException";

    @ArchTest
    public static final ArchRule JANUS_EXCEPTION_HIERARCHY = classes().that().areAssignableTo(Throwable.class)
            .should().beAssignableTo(BASE_EXCEPTION).allowEmptyShould(true);

    @ArchTest
    public static final ArchRule ONLY_CONSTRUCT_JANUS_EXCEPTIONS = noClasses().should()
            .callConstructorWhere(new DescribedPredicate<>("construct exceptions outside the Janus hierarchy") {
                @Override
                public boolean test(JavaConstructorCall call) {
                    var target = call.getTargetOwner();
                    boolean exception = target.isAssignableTo(Throwable.class);
                    boolean janusException = target.isAssignableTo(BASE_EXCEPTION);
                    boolean superclassConstructor = call.getOrigin() instanceof JavaConstructor
                            && call.getOriginOwner().isAssignableTo(target.getName());
                    return exception && !janusException && !superclassConstructor
                            && !target.isEquivalentTo(MatchException.class);
                }
            });

    private ExceptionRules() {
    }
}
