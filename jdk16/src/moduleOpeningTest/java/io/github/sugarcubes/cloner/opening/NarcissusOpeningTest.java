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

import java.net.Proxy;
import java.util.List;
import java.util.TreeSet;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import io.github.sugarcubes.cloner.Cloner;
import io.github.sugarcubes.cloner.Cloners;
import io.github.sugarcubes.cloner.FieldAccess;
import io.github.sugarcubes.cloner.ModuleOpening;
import io.github.sugarcubes.cloner.Toolsets;

/**
 * Reflection on Narcissus: members are accessible, packages stay closed.
 */
class NarcissusOpeningTest {

    @BeforeAll
    static void noAddOpens() {
        OpeningTesting.assertNoAddOpens();
    }

    @Test
    void narcissusOpening() {
        Assertions.assertTrue(Toolsets.isAvailable(ModuleOpening.NARCISSUS));
        OpeningTesting.assertClones(Toolsets.builder()
            .moduleOpening(ModuleOpening.NARCISSUS)
            .fieldAccess(FieldAccess.REFLECTION)
            .build());
        // only the members became accessible
        OpeningTesting.assertNoAddOpens();
    }

    /**
     * The field access of Narcissus reads the static fields of the JDK too: its sentinels are constants of classes,
     * shared by the clones.
     */
    @Test
    void sentinelsOfTheJdkAreSharedWithNarcissusFieldAccess() {
        Cloner cloner = Cloners.builder().toolset(Toolsets.narcissus()).build();

        Assertions.assertTrue(cloner.clone(new TreeSet<>(List.of("a"))).remove("a"));
        Assertions.assertSame(Proxy.NO_PROXY, cloner.clone(new Object[] {Proxy.NO_PROXY})[0]);
    }

}
