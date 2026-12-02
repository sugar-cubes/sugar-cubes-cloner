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
package io.github.sugarcubes.cloner.opening;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.sugarcubes.cloner.Cloner;
import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.Cloners;
import io.github.sugarcubes.cloner.FieldAccess;
import io.github.sugarcubes.cloner.Toolsets;

/**
 * The cloner in a JVM which denies the mutation of final fields by deep reflection (JEP 500, JDK 26+), alone or with
 * {@code Unsafe} memory access denied and the mutation enabled for the cloner: the default toolset writes final fields
 * by {@code Unsafe} or by the enabled reflection, a denied mechanism explains itself.
 */
class FinalFieldMutationTest {

    private static final List<String> JVM_OPTIONS = ManagementFactory.getRuntimeMXBean().getInputArguments();

    static class WithFinals {

        final int value;

        final List<Object> list;

        WithFinals(int value, List<Object> list) {
            this.value = value;
            this.list = list;
        }

    }

    private static boolean mutationEnabled() {
        return JVM_OPTIONS.stream().anyMatch(option -> option.startsWith("--enable-final-field-mutation="));
    }

    private static boolean unsafeDenied() {
        return JVM_OPTIONS.contains("--sun-misc-unsafe-memory-access=deny");
    }

    @BeforeAll
    static void deniedWithoutAddOpens() {
        OpeningTesting.assertNoAddOpens();
        Assertions.assertTrue(JVM_OPTIONS.contains("--illegal-final-field-mutation=deny"), JVM_OPTIONS.toString());
    }

    @ParameterizedTest(name = "generated copiers: {0}")
    @ValueSource(booleans = {true, false})
    void defaultsWriteFinalFields(boolean generated) {
        List<Object> list = new ArrayList<>(List.of("a"));
        WithFinals original = new WithFinals(1, list);

        WithFinals clone = Cloners.builder().generatedCopiers(generated).build().clone(original);

        Assertions.assertEquals(1, clone.value);
        Assertions.assertEquals(list, clone.list);
        Assertions.assertNotSame(list, clone.list);
    }

    @Test
    void reflectionWritesFinalFieldsIfEnabled() {
        Assumptions.assumeTrue(mutationEnabled(), "--enable-final-field-mutation");

        WithFinals clone = Cloners.builder().toolset(Toolsets.reflection()).build().clone(new WithFinals(2, null));

        Assertions.assertEquals(2, clone.value);
    }

    @Test
    void deniedMutationIsExplained() {
        Assumptions.assumeFalse(mutationEnabled(), "--enable-final-field-mutation");
        Cloner cloner = Cloners.builder().toolset(Toolsets.reflection()).build();

        ClonerException e = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(new WithFinals(3, null)));

        Assertions.assertTrue(e.getMessage().contains("--enable-final-field-mutation"), e.getMessage());
    }

    @Test
    void deniedUnsafeIsExplained() {
        Assumptions.assumeTrue(unsafeDenied(), "--sun-misc-unsafe-memory-access=deny");

        Assertions.assertFalse(Toolsets.isAvailable(FieldAccess.UNSAFE));
        ClonerException e = Assertions.assertThrows(ClonerException.class, Toolsets::unsafe);
        Assertions.assertTrue(e.getMessage().contains("--sun-misc-unsafe-memory-access"), e.getMessage());
    }

}
