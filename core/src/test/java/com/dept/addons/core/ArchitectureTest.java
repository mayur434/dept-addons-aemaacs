package com.dept.addons.core;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/**
 * The package rules of CONTRIBUTING.md: each add-on has its own package, they never use each other, and what both need lives
 * in {@code common}, which knows neither. A new add-on adds its package here.
 */
@AnalyzeClasses(packages = "com.dept.addons.core", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    private static final String COMMON = "com.dept.addons.core.common..";
    private static final String INVENTORY = "com.dept.addons.core.inventory..";
    private static final String AUDIT = "com.dept.addons.core.audit..";
    /** The parked request model that Component Audit replaces; remove this entry together with the package. */
    private static final String PARKED = "com.dept.addons.core.contentanalysis..";

    @ArchTest
    static final ArchRule everyClassBelongsToCommonOrToOneAddOn =
            classes().should().resideInAnyPackage(COMMON, INVENTORY, AUDIT, PARKED);

    @ArchTest
    static final ArchRule commonKnowsNoAddOn =
            noClasses().that().resideInAPackage(COMMON).should().dependOnClassesThat().resideInAnyPackage(INVENTORY, AUDIT);

    @ArchTest
    static final ArchRule componentInventoryDoesNotUseComponentAudit =
            noClasses().that().resideInAPackage(INVENTORY).should().dependOnClassesThat().resideInAPackage(AUDIT)
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule componentAuditDoesNotUseComponentInventory =
            noClasses().that().resideInAPackage(AUDIT).should().dependOnClassesThat().resideInAPackage(INVENTORY)
                    .allowEmptyShould(true);

    @ArchTest
    static final ArchRule thePackagesOfCommonDoNotDependOnEachOtherInACircle =
            slices().matching("com.dept.addons.core.common.(*)..").should().beFreeOfCycles();
}
