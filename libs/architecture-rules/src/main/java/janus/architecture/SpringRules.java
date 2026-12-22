package janus.architecture;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;

public final class SpringRules {

    private static final String REST_CONTROLLER = "org.springframework.web.bind.annotation.RestController";
    private static final String REQUEST_MAPPING = "org.springframework.web.bind.annotation.RequestMapping";
    private static final String TRANSACTIONAL = "org.springframework.transaction.annotation.Transactional";
    private static final String JAKARTA_TRANSACTIONAL = "jakarta.transaction.Transactional";
    private static final String CONFIGURATION = "org.springframework.context.annotation.Configuration";
    private static final String BEAN = "org.springframework.context.annotation.Bean";
    private static final String WEB = "janus..adapter.in.web..";
    private static final String VALUE = "org.springframework.beans.factory.annotation.Value";

    @ArchTest
    public static final ArchRule CONTROLLER_CONVENTIONS = classes().that().areAnnotatedWith(REST_CONTROLLER)
            .should().resideInAPackage(WEB).andShould().haveSimpleNameEndingWith("Controller")
            .andShould().bePublic().allowEmptyShould(true);

    @ArchTest
    public static final ArchRule PUBLIC_HTTP_HANDLERS = methods().that().areAnnotatedWith(REQUEST_MAPPING)
            .or().areMetaAnnotatedWith(REQUEST_MAPPING).should().bePublic().allowEmptyShould(true);

    @ArchTest
    public static final ArchRule NO_WEB_CLASS_TRANSACTIONS = noClasses().that().resideInAPackage(WEB)
            .should().beAnnotatedWith(TRANSACTIONAL).orShould().beAnnotatedWith(JAKARTA_TRANSACTIONAL)
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule NO_WEB_METHOD_TRANSACTIONS = noMethods().that().areDeclaredInClassesThat().resideInAPackage(WEB)
            .should().beAnnotatedWith(TRANSACTIONAL).orShould().beAnnotatedWith(JAKARTA_TRANSACTIONAL)
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule CONSTRUCTOR_INJECTION = NO_CLASSES_SHOULD_USE_FIELD_INJECTION;

    @ArchTest
    public static final ArchRule NO_METHOD_INJECTION = noMethods()
            .should().beAnnotatedWith("org.springframework.beans.factory.annotation.Autowired")
            .orShould().beAnnotatedWith("jakarta.inject.Inject")
            .orShould().beAnnotatedWith("javax.inject.Inject")
            .orShould().beAnnotatedWith("jakarta.annotation.Resource")
            .orShould().beAnnotatedWith(VALUE);

    @ArchTest
    public static final ArchRule NO_STANDARD_STREAMS = NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;

    @ArchTest
    public static final ArchRule CONFIGURATIONS_DISABLE_PROXYING = classes().that().areAnnotatedWith(CONFIGURATION)
            .should(new ArchCondition<>("set proxyBeanMethods to false") {
                @Override
                public void check(JavaClass type, ConditionEvents events) {
                    Object proxyBeanMethods = type.getAnnotationOfType(CONFIGURATION)
                            .get("proxyBeanMethods").orElse(true);
                    if (!Boolean.FALSE.equals(proxyBeanMethods)) {
                        events.add(SimpleConditionEvent.violated(type,
                                type.getName() + " must set @Configuration(proxyBeanMethods = false)"));
                    }
                }
            });

    @ArchTest
    public static final ArchRule BEAN_FACTORY_VISIBILITY = methods().that().areAnnotatedWith(BEAN)
            .should(new ArchCondition<>("be private, or protected in an abstract configuration") {
                @Override
                public void check(JavaMethod method, ConditionEvents events) {
                    boolean privateFactory = method.getModifiers().contains(JavaModifier.PRIVATE);
                    boolean inheritedFactory = method.getModifiers().contains(JavaModifier.PROTECTED)
                            && method.getOwner().getModifiers().contains(JavaModifier.ABSTRACT);
                    if (!privateFactory && !inheritedFactory) {
                        events.add(SimpleConditionEvent.violated(method,
                                method.getFullName() + " must be private or protected in an abstract configuration"));
                    }
                }
            });

    private SpringRules() {
    }
}
