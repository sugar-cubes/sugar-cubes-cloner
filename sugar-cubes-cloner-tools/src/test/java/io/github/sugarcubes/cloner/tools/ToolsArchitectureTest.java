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
package io.github.sugarcubes.cloner.tools;

import static com.tngtech.archunit.base.DescribedPredicate.not;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

/**
 * The rules of the architecture of the build tools: the common part in {@code tools}, the annotation processor, the
 * Maven and the Gradle plugins on it; of the cloner they use only the classes copied into their jar.
 *
 * @author Maxim Butov
 */
class ToolsArchitectureTest {

    private static final String CLONER = "io.github.sugarcubes.cloner";

    private static final String TOOLS = CLONER + ".tools";

    private static final JavaClasses CLASSES = new ClassFileImporter()
        .withImportOption(new ImportOption.DoNotIncludeTests())
        .importPackages(TOOLS);

    @Test
    void usesOnlyCopiedClassesOfCloner() {
        // see ClonerClassesTest: the jar has the packages bytecode and enhancement of the cloner
        noClasses().should().dependOnClassesThat(resideInAPackage(CLONER + "..")
                .and(not(resideInAnyPackage(TOOLS + "..", CLONER + ".bytecode..", CLONER + ".enhancement.."))))
            .check(CLASSES);
    }

    @Test
    void packagesHaveNoCycles() {
        slices().matching(TOOLS + ".(*)..").should().beFreeOfCycles().check(CLASSES);
    }

    @Test
    void commonPartDependsOnNoTool() {
        noClasses().that().resideInAPackage(TOOLS)
            .should().dependOnClassesThat().resideInAnyPackage(TOOLS + ".gradle..", TOOLS + ".maven..",
                TOOLS + ".processor..")
            .check(CLASSES);
    }

    @Test
    void pluginsAreIndependent() {
        // the Gradle plugin adds the annotation processor to the compilation, nothing uses a plugin
        noClasses().that().resideOutsideOfPackage(TOOLS + ".gradle..")
            .should().dependOnClassesThat().resideInAPackage(TOOLS + ".gradle..")
            .check(CLASSES);
        noClasses().that().resideOutsideOfPackage(TOOLS + ".maven..")
            .should().dependOnClassesThat().resideInAPackage(TOOLS + ".maven..")
            .check(CLASSES);
    }

}
