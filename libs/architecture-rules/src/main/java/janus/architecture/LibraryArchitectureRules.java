package janus.architecture;

import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.junit.ArchTests;

public final class LibraryArchitectureRules {

    @ArchTest
    public static final ArchTests SPRING = ArchTests.in(SpringRules.class);

    @ArchTest
    public static final ArchTests EXCEPTIONS = ArchTests.in(ExceptionRules.class);

    @ArchTest
    public static final ArchTests DEPENDENCIES = ArchTests.in(DependencyRules.class);

    private LibraryArchitectureRules() {
    }
}
