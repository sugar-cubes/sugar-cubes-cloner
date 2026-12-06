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

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.codeUnits;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noCodeUnits;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.util.Optional;
import java.util.Set;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.AccessTarget;
import com.tngtech.archunit.core.domain.JavaCall;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaCodeUnit;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaModifier;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import io.github.sugarcubes.cloner.util.HotPath;
import org.junit.jupiter.api.Test;

/**
 * The rules of the code marked by {@link HotPath} in all {@code jdk*} modules, see "Hot paths" in CONTRIBUTING.md.
 *
 * @author Maxim Butov
 */
class HotPathTest {

    private static final String API = "io.github.sugarcubes.cloner";

    /**
     * {@code FreqInlineSize} of HotSpot (JDK 8 and later): a hot method with larger bytecode is not inlined.
     */
    private static final int FREQ_INLINE_SIZE = 325;

    private static final Set<String> REFLECTION_LOOKUPS = Set.of("getDeclaredField", "getDeclaredFields",
        "getDeclaredMethod", "getDeclaredMethods", "getDeclaredConstructor", "getDeclaredConstructors", "getField",
        "getFields", "getMethod", "getMethods", "getConstructor", "getConstructors");

    /**
     * Methods and constructors marked by {@link HotPath}, instance methods declared by the marked types.
     */
    private static final DescribedPredicate<JavaCodeUnit> HOT = DescribedPredicate.describe("are hot", unit ->
        unit.isAnnotatedWith(HotPath.class)
            || (unit instanceof JavaMethod && unit.getOwner().isAnnotatedWith(HotPath.class)
                && !unit.getModifiers().contains(JavaModifier.STATIC)
                && !unit.getModifiers().contains(JavaModifier.SYNTHETIC)
                && !unit.getModifiers().contains(JavaModifier.BRIDGE)));

    /**
     * Calls which allocate helper objects or search: streams, new instances of {@link Optional} (reading a cached one
     * is cheap), lookups of the reflection. Formatting of messages is not checked: it is on the paths of errors, which
     * the rule cannot tell from the others.
     */
    private static final DescribedPredicate<AccessTarget.CodeUnitCallTarget> HEAVY = DescribedPredicate.describe(
        "streams, new instances of Optional or lookups of the reflection", target ->
            target.getOwner().getPackageName().equals("java.util.stream")
                || (target.getOwner().isEquivalentTo(Optional.class)
                    && target.getRawReturnType().isEquivalentTo(Optional.class))
                || (target.getOwner().isEquivalentTo(Class.class) && REFLECTION_LOOKUPS.contains(target.getName())));

    private static final JavaClasses CLASSES = new ClassFileImporter()
        .withImportOption(new ImportOption.DoNotIncludeTests())
        .withImportOption(location -> !location.contains("testFixtures") && !location.contains("test-fixtures"))
        .importPackages(API);

    @Test
    void hotMethodsAreInlined() {
        codeUnits().that(HOT).should(haveBytecodeAtMost(FREQ_INLINE_SIZE)).check(CLASSES);
    }

    @Test
    void hotMethodsCallNoHeavyCode() {
        noCodeUnits().that(HOT).should(call(HEAVY)).check(CLASSES);
    }

    private static ArchCondition<JavaCodeUnit> haveBytecodeAtMost(int size) {
        return new ArchCondition<>("have bytecode of at most " + size + " bytes") {

            @Override
            public void check(JavaCodeUnit unit, ConditionEvents events) {
                int length = codeLength(unit);
                if (length > size) {
                    events.add(SimpleConditionEvent.violated(unit, String.format("%s has bytecode of %d bytes in %s",
                        unit.getDescription(), length, unit.getSourceCodeLocation())));
                }
            }

        };
    }

    private static ArchCondition<JavaCodeUnit> call(DescribedPredicate<AccessTarget.CodeUnitCallTarget> targets) {
        return new ArchCondition<>("call " + targets.getDescription()) {

            @Override
            public void check(JavaCodeUnit unit, ConditionEvents events) {
                for (JavaCall<?> call : unit.getCallsFromSelf()) {
                    if (targets.test(call.getTarget())) {
                        events.add(SimpleConditionEvent.satisfied(call, call.getDescription()));
                    }
                }
            }

        };
    }

    /**
     * Returns the size of the bytecode of the method or constructor, 0 if it is abstract.
     */
    private static int codeLength(JavaCodeUnit unit) {
        ClassModel model;
        try (InputStream in = unit.getOwner().getSource().orElseThrow().getUri().toURL().openStream()) {
            model = ClassFile.of().parse(in.readAllBytes());
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return model.methods().stream()
            .filter(method -> method.methodName().equalsString(unit.getName())
                && method.methodType().equalsString(unit.getDescriptor()))
            .findFirst()
            .flatMap(method -> method.findAttribute(Attributes.code()))
            .map(code -> code.codeLength())
            .orElse(0);
    }

}
