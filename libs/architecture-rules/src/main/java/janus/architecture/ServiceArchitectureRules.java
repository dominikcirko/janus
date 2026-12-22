package janus.architecture;

import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.junit.ArchTests;

public final class ServiceArchitectureRules {

    @ArchTest
    public static final ArchTests LAYERS = ArchTests.in(LayerRules.class);

    @ArchTest
    public static final ArchTests SHARED = ArchTests.in(LibraryArchitectureRules.class);

    private ServiceArchitectureRules() {
    }
}
