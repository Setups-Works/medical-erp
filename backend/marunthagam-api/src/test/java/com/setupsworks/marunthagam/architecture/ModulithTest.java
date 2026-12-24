package com.setupsworks.marunthagam.architecture;

import com.setupsworks.marunthagam.MarunthagamApplication;

import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;

/** Fails the build if a module reaches into another module's internals or modules form a cycle. */
class ModulithTest {

    @Test
    void modulesRespectBoundaries() {
        ApplicationModules.of(MarunthagamApplication.class).verify();
    }
}
