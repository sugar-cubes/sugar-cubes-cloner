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

import java.lang.foreign.Arena;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import io.github.sugarcubes.cloner.platform.JdkPlatform;

/**
 * Tests of the objects of the foreign function and memory API: native memory is owned by arenas, which are shared.
 *
 * @author Maxim Butov
 */
class ForeignMemoryTest {

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void arenasAreShared(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).build();
        try (Arena shared = Arena.ofShared(); Arena confined = Arena.ofConfined()) {
            Arena auto = Arena.ofAuto();
            Object[] originals = {shared, confined, auto, Arena.global(), shared.allocate(8).scope()};

            Object[] clones = cloner.clone(originals);

            for (int k = 0; k < originals.length; k++) {
                Assertions.assertSame(originals[k], clones[k]);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void nativeSegmentIsViewOfSameMemory(CloningMode mode) {
        try (Arena arena = Arena.ofShared()) {
            MemorySegment original = arena.allocate(8);

            MemorySegment clone = Cloners.builder().mode(mode).build().clone(original);

            Assertions.assertSame(original.scope(), clone.scope());
            Assertions.assertEquals(original.address(), clone.address());
            clone.set(ValueLayout.JAVA_LONG, 0, 42);
            Assertions.assertEquals(42, original.get(ValueLayout.JAVA_LONG, 0));
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void heapSegmentIsCopied(CloningMode mode) {
        MemorySegment original = MemorySegment.ofArray(new int[] {1, 2});

        MemorySegment clone = Cloners.builder().mode(mode).build().clone(original);

        clone.setAtIndex(ValueLayout.JAVA_INT, 0, 42);
        Assertions.assertEquals(1, original.getAtIndex(ValueLayout.JAVA_INT, 0));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void linkersAreShared(CloningMode mode) {
        Linker linker = Linker.nativeLinker();
        SymbolLookup lookup = linker.defaultLookup();

        Object[] clone = Cloners.builder().mode(mode).build().clone(new Object[] {linker, lookup});

        Assertions.assertSame(linker, clone[0]);
        Assertions.assertSame(lookup, clone[1]);
    }

    @Test
    void scopedValuesAreShared() throws ClassNotFoundException {
        // a preview API on JDK 24
        Assertions.assertTrue(JdkPlatform.current().typeKinds().isRuntime(Class.forName("java.lang.ScopedValue")));
    }

}
