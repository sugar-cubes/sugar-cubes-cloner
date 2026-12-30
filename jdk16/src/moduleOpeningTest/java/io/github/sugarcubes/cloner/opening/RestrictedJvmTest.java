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

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.sugarcubes.cloner.Cloner;
import io.github.sugarcubes.cloner.Cloners;
import io.github.sugarcubes.cloner.ModuleOpening;
import io.github.sugarcubes.cloner.Toolset;
import io.github.sugarcubes.cloner.Toolsets;

/**
 * Default toolset in a JVM which denies {@code Unsafe} memory access, and native access or the mutation of final fields
 * in the strictest runs: the expected module opening and field access are given by the system properties
 * {@code expectedOpening} and {@code expectedFieldAccess}.
 */
class RestrictedJvmTest {

    static class Counted {

        static final AtomicInteger CONSTRUCTED = new AtomicInteger();

        private final int value;

        Counted(int value) {
            this.value = value;
            CONSTRUCTED.incrementAndGet();
        }

    }

    @BeforeAll
    static void noAddOpens() {
        OpeningTesting.assertNoAddOpens();
    }

    @Test
    void defaultsAvoidDeniedMechanisms() {
        ModuleOpening opening = ModuleOpening.valueOf(System.getProperty("expectedOpening"));
        Toolset toolset = Toolsets.defaults();

        // allocateInstance is not memory access, the JVM does not deny it
        Assertions.assertEquals(String.format("Toolset[moduleOpening=%s, allocation=[UNSAFE, REFLECTION_FACTORY], "
            + "constructorFallback=constructors, fieldAccess=[%s]]", opening, System.getProperty("expectedFieldAccess")),
            toolset.toString());
        Counted original = new Counted(7);
        int constructed = Counted.CONSTRUCTED.get();

        Counted clone = Cloners.clone(original);

        Assertions.assertEquals(7, clone.value);
        Assertions.assertEquals(constructed, Counted.CONSTRUCTED.get());
        if (opening != ModuleOpening.NONE) {
            OpeningTesting.assertClones(toolset);
        }
    }

    /**
     * Final fields of the JDK: a package opened by the agent is not open enough to write them by reflection since
     * JDK 26.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void finalFieldsOfTheJdkAreWritten(boolean generatedCopiers) {
        Assumptions.assumeTrue("INSTRUMENTATION".equals(System.getProperty("expectedOpening")), "the agent");
        Cloner cloner = Cloners.builder().generatedCopiers(generatedCopiers).build();
        TreeMap<List<String>, String> map = new TreeMap<>(Comparator.comparing(List::size));
        map.put(new ArrayList<>(List.of("a")), "b");
        for (Object original : new Object[] {map, Optional.of(new ArrayList<>(List.of("a"))),
            Collections.unmodifiableList(new ArrayList<>(List.of("a"))), new CopyOnWriteArrayList<>(List.of("a", "b")),
            new TreeSet<>(Set.of("a", "b")), new OwnMap()}) {
            Object clone = cloner.clone(original);

            Assertions.assertNotSame(original, clone);
            Assertions.assertEquals(original, clone);
        }
    }

    static final class OwnMap extends HashMap<String, String> {

        private static final long serialVersionUID = 1L;

        final int number = Integer.parseInt("1");

        OwnMap() {
            put("a", "b");
        }

    }

}
