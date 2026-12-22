package janus.architecture;

import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

public final class LayerRules {

    private static final String DOMAIN = "janus..domain..";
    private static final String APPLICATION = "janus..application..";
    private static final String ADAPTERS = "janus..adapter..";
    private static final String SERVICES = "janus..application.service..";
    private static final String USE_CASE_PORTS = "janus..application.port.usecase";
    private static final String OUTBOUND_PORTS = "janus..application.port.out";
    private static final String MODELS = "janus..application.port.usecase.model..";
    private static final String WEB = "janus..adapter.in.web..";
    private static final String KAFKA = "janus..adapter.in.kafka..";
    private static final String PERSISTENCE = "janus..adapter.out.persistence..";
    private static final String ENTITIES = "janus..adapter.out.persistence.entity..";
    private static final String ENTITY_ANNOTATION = "jakarta.persistence.Entity";
    private static final String SPRING_DATA_REPOSITORY = "org.springframework.data.repository.Repository";

    @ArchTest
    public static final ArchRule NO_OAUTH_FEATURE_CYCLES = slices().matching("janus.auth.oauth2.(*)..")
            .should().beFreeOfCycles().allowEmptyShould(true);

    @ArchTest
    public static final ArchRule DOMAIN_DEPENDENCIES = noClasses().that().resideInAPackage(DOMAIN)
            .should().dependOnClassesThat().resideInAnyPackage(APPLICATION, ADAPTERS)
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule APPLICATION_DEPENDENCIES = noClasses().that().resideInAPackage(APPLICATION)
            .should().dependOnClassesThat().resideInAPackage(ADAPTERS);

    @ArchTest
    public static final ArchRule USE_CASES_ARE_INTERFACES = classes().that().resideInAPackage(USE_CASE_PORTS)
            .should().beInterfaces().andShould().haveSimpleNameEndingWith("UseCase");

    @ArchTest
    public static final ArchRule USE_CASE_IMPLEMENTATIONS = classes().that().implement(resideInAPackage(USE_CASE_PORTS))
            .should().resideInAPackage(SERVICES);

    @ArchTest
    public static final ArchRule INBOUND_ADAPTERS_USE_PORTS = noClasses().that().resideInAnyPackage(WEB, KAFKA)
            .should().dependOnClassesThat().resideInAPackage(SERVICES);

    @ArchTest
    public static final ArchRule OUTBOUND_PORTS_ARE_INTERFACES = classes().that().resideInAPackage(OUTBOUND_PORTS)
            .should().beInterfaces();

    @ArchTest
    public static final ArchRule OUTBOUND_IMPLEMENTATIONS = classes().that().implement(resideInAPackage(OUTBOUND_PORTS))
            .should().resideInAPackage("janus..adapter.out..");

    @ArchTest
    public static final ArchRule OUTBOUND_ADAPTERS_DO_NOT_CALL_SERVICES = noClasses().that().resideInAPackage("janus..adapter.out..")
            .should().dependOnClassesThat().resideInAPackage(SERVICES);

    @ArchTest
    public static final ArchRule WEB_DOES_NOT_ACCESS_PERSISTENCE = noClasses().that().resideInAPackage(WEB)
            .should().dependOnClassesThat().resideInAPackage(PERSISTENCE);

    @ArchTest
    public static final ArchRule INPUT_OUTPUT_LOCATION = classes().that().haveSimpleNameEndingWith("Input")
            .or().haveSimpleNameEndingWith("Output").should().resideInAPackage(MODELS)
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule MODEL_DEPENDENCIES = noClasses().that().resideInAPackage(MODELS)
            .should().dependOnClassesThat().resideInAnyPackage(ADAPTERS, "jakarta.persistence..",
                    "jakarta.servlet..", "org.springframework.web..", "org.springframework.data.jpa..");

    @ArchTest
    public static final ArchRule TRANSPORT_DTO_LOCATION = classes().that().haveSimpleNameEndingWith("Request")
            .or().haveSimpleNameEndingWith("Response")
            .should().resideInAnyPackage("janus..adapter.in.web.dto..", "janus..adapter.out.http.dto..")
            .allowEmptyShould(true);

    @ArchTest
    public static final ArchRule WEB_MAPPER_LOCATION = classes().that().haveSimpleNameEndingWith("WebMapper")
            .should().resideInAPackage("janus..adapter.in.web.mapper..");

    @ArchTest
    public static final ArchRule PERSISTENCE_MAPPER_LOCATION = classes().that().haveSimpleNameEndingWith("PersistenceMapper")
            .should().resideInAPackage("janus..adapter.out.persistence.mapper..");

    @ArchTest
    public static final ArchRule ENTITY_LOCATION = classes().that().areAnnotatedWith(ENTITY_ANNOTATION)
            .should().resideInAPackage(ENTITIES);

    @ArchTest
    public static final ArchRule JPA_REPOSITORY_LOCATION = classes().that().areAssignableTo(SPRING_DATA_REPOSITORY)
            .should().resideInAPackage(PERSISTENCE);

    private LayerRules() {
    }
}
