/*
 * Copyright 2017-2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.github.sugarcubes.cloner;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.belongTo;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.simpleName;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import java.util.Arrays;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

/**
 * The rules of the architecture of the classes of all {@code jdk*} modules: the dependencies of the packages.
 *
 * <p>The packages of the API ({@code io.github.sugarcubes.cloner} and {@code spi}) are the base of the others: the
 * engine and the mechanisms implement their interfaces. A few classes of the API are also entry points which create
 * the engine and the mechanisms; the rest of the API knows nothing of the implementation. Below the API the
 * implementation is layered: the agent on the engine (with the generated copiers) and the enhancement of classes, they
 * on the mechanisms of the toolset (allocation, field access, reflection, {@code Unsafe}, bytecode, the platforms), all
 * of them on the utilities.</p>
 *
 * @author Maxim Butov
 */
class ArchitectureTest {

    private static final String API = "io.github.sugarcubes.cloner";

    private static final String SPI = API + ".spi";

    private static final String[] IMPLEMENTATION = {API + ".agent..", API + ".allocation..", API + ".bytecode..",
        API + ".engine..", API + ".enhancement..", API + ".fields..", API + ".generation..", API + ".platform..",
        API + ".reflection..", API + ".unsafe..", API + ".util.."};

    /**
     * The classes of the API which create the implementation, with their nested classes. {@link ObjectCopier} has the
     * copiers of the engine as its constants; the classes of the mechanisms, not public, create the mechanisms which
     * {@link ToolsetBuilder} chooses.
     */
    private static final DescribedPredicate<JavaClass> ENTRY_POINTS = belongTo(simpleName("ObjectCopier")
        .or(simpleName("ReflectionClonerBuilder"))
        .or(simpleName("ToolsetBuilder"))
        .or(simpleName("ToolsetMechanisms"))
        .or(simpleName("AllocationMechanisms"))
        .or(simpleName("FieldAccessMechanisms"))
        .or(simpleName("ToolsetDetection")))
        .as("entry points");

    private static final JavaClasses CLASSES = new ClassFileImporter()
        .withImportOption(new ImportOption.DoNotIncludeTests())
        .withImportOption(location -> !location.contains("testFixtures") && !location.contains("test-fixtures"))
        .importPackages(API);

    @Test
    void packagesHaveNoCycles() {
        slices().matching(API + ".(*)..").should().beFreeOfCycles().check(CLASSES);
    }

    @Test
    void layersOfImplementation() {
        layeredArchitecture()
            .consideringOnlyDependenciesInLayers()
            .layer("API").definedBy(API, SPI)
            .layer("Agent").definedBy(API + ".agent..")
            .layer("Engine").definedBy(API + ".engine..", API + ".generation..")
            .layer("Enhancement").definedBy(API + ".enhancement..")
            .layer("Toolset").definedBy(API + ".allocation..", API + ".bytecode..", API + ".fields..",
                API + ".platform..", API + ".reflection..", API + ".unsafe..")
            .layer("Util").definedBy(API + ".util..")
            .whereLayer("Agent").mayNotBeAccessedByAnyLayer()
            .whereLayer("Engine").mayOnlyBeAccessedByLayers("API")
            .whereLayer("Enhancement").mayOnlyBeAccessedByLayers("Agent")
            .whereLayer("Toolset").mayOnlyBeAccessedByLayers("API", "Agent", "Engine", "Enhancement")
            .check(CLASSES);
    }

    @Test
    void utilitiesDependOnApiOnly() {
        noClasses().that().resideInAPackage(API + ".util..")
            .should().dependOnClassesThat().resideInAnyPackage(without(API + ".util.."))
            .check(CLASSES);
    }

    @Test
    void spiDependsOnApiOnly() {
        noClasses().that().resideInAPackage(SPI)
            .should().dependOnClassesThat().resideInAnyPackage(IMPLEMENTATION)
            .check(CLASSES);
    }

    @Test
    void onlyEntryPointsOfApiCreateImplementation() {
        noClasses().that().resideInAPackage(API).and(not(ENTRY_POINTS))
            .should().dependOnClassesThat().resideInAnyPackage(without(API + ".util.."))
            .check(CLASSES);
    }

    private static String[] without(String excluded) {
        return Arrays.stream(IMPLEMENTATION).filter(p -> !p.equals(excluded)).toArray(String[]::new);
    }

}
