package com.arbitaja.backend.common;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.syntax.ArchRuleDefinition;
import org.junit.jupiter.api.Test;

/**
 * The shared {@code common} package (security config, health, error format, OpenAPI)
 * is used by every module, so it must not depend on any of them.
 */
class CommonArchitectureTest {

    private final JavaClasses classes = new ClassFileImporter()
        .withImportOption(new ImportOption.DoNotIncludeTests())
        .importPackages("com.arbitaja.backend..");

    @Test
    void common_should_not_depend_on_modules() {
        ArchRuleDefinition.noClasses()
            .that().resideInAPackage("com.arbitaja.backend.common..")
            .should().dependOnClassesThat()
            .resideInAnyPackage(
                "com.arbitaja.backend.pam..",
                "com.arbitaja.backend.competition..",
                "com.arbitaja.backend.scoring.."
            )
            .check(classes);
    }
}
