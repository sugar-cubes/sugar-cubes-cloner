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

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Restrictions of newer JDKs on the mechanisms of the toolsets, see docs/src/markdown/java-versions.md: JDK 28 refuses
 * {@code ReflectionFactory} for classes which are not serializable, JDK 26+ checks the mutation of final fields
 * (JEP 500). The JVMs which deny mechanisms are tested by the tasks of the {@code moduleOpeningTest} source set.
 */
class JvmRestrictionsTest {

    /**
     * Counts the calls of its constructor, has no final fields.
     */
    static class Counted {

        static int created;

        int value;

        List<Object> list = new ArrayList<>();

        Counted(int value) {
            created++;
            this.value = value;
        }

    }

    /**
     * Serializable, so is its only superclass: JDK 28 lets {@code ReflectionFactory} create it.
     */
    static class SerializableCounted implements Serializable {

        private static final long serialVersionUID = 1L;

        static int created;

        int value;

        SerializableCounted(int value) {
            created++;
            this.value = value;
        }

    }

    /**
     * Has final fields.
     */
    static class WithFinals {

        final int value;

        final List<Object> list;

        WithFinals(int value, List<Object> list) {
            this.value = value;
            this.list = list;
        }

    }

    static Stream<Arguments> toolsets() {
        return Stream.of(
            Arguments.of("defaults", (Supplier<Toolset>) Toolsets::defaults),
            Arguments.of("conservative", (Supplier<Toolset>) Toolsets::conservative),
            Arguments.of("reflection", (Supplier<Toolset>) Toolsets::reflection));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("toolsets")
    void instancesAreCreatedWithoutConstructors(String name, Supplier<Toolset> toolset) {
        Cloner cloner = Cloners.builder().toolset(toolset.get()).build();
        Counted counted = new Counted(1);
        counted.list.add("a");
        SerializableCounted serializable = new SerializableCounted(2);
        int created = Counted.created;
        int serializableCreated = SerializableCounted.created;

        Counted countedClone = cloner.clone(counted);
        SerializableCounted serializableClone = cloner.clone(serializable);

        Assertions.assertEquals(created, Counted.created);
        Assertions.assertEquals(serializableCreated, SerializableCounted.created);
        Assertions.assertEquals(1, countedClone.value);
        Assertions.assertEquals(List.of("a"), countedClone.list);
        Assertions.assertNotSame(counted.list, countedClone.list);
        Assertions.assertEquals(2, serializableClone.value);
    }

    @Test
    void defaultToolsetWritesFinalFields() {
        List<Object> list = new ArrayList<>(List.of("a"));
        WithFinals original = new WithFinals(1, list);

        for (boolean generated : new boolean[] {true, false}) {
            WithFinals clone = Cloners.builder().generatedCopiers(generated).build().clone(original);

            Assertions.assertEquals(1, clone.value);
            Assertions.assertEquals(list, clone.list);
            Assertions.assertNotSame(list, clone.list);
        }
    }

}
