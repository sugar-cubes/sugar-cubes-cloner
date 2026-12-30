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
package io.github.sugarcubes.cloner.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * The holes against a plain list.
 */
class HolesTest {

    private static long hash(Object slot) {
        return System.identityHashCode(slot);
    }

    /**
     * Compares the entries, in any order: the entries of the same slot do not differ.
     */
    private static void assertSame(List<CloneSlot> expected, Holes holes, String name) {
        Assertions.assertEquals(expected.isEmpty(), holes.isEmpty(), name);
        long[] slots = expected.stream().mapToLong(HolesTest::hash).sorted().toArray();
        Assertions.assertArrayEquals(slots, Arrays.stream(holes.toArray()).mapToLong(HolesTest::hash).sorted().toArray(),
            name);
    }

    @Test
    void entriesAreRemovedInAnyOrder() {
        for (int seed = 0; seed < 1000; seed++) {
            Random random = new Random(seed);
            List<CloneSlot> slots = new ArrayList<>();
            for (int k = 1 + random.nextInt(200); k > 0; k--) {
                slots.add(new SingleThreadCloneSlot(new Object()));
            }
            Holes holes = new Holes();
            List<CloneSlot> expected = new ArrayList<>();
            int adding = 1 + random.nextInt(9);
            for (int step = 0; step < 1000; step++) {
                if (random.nextInt(10) < adding) {
                    CloneSlot slot = slots.get(random.nextInt(slots.size()));
                    holes.add(slot);
                    expected.add(slot);
                }
                else if (!expected.isEmpty()) {
                    holes.remove(expected.remove(random.nextInt(expected.size())));
                }
                if (random.nextInt(50) == 0) {
                    assertSame(expected, holes, "seed " + seed + ", step " + step);
                }
                Assertions.assertEquals(expected.isEmpty(), holes.isEmpty());
            }
            while (!expected.isEmpty()) {
                Assertions.assertFalse(holes.isEmpty());
                holes.remove(expected.remove(random.nextInt(expected.size())));
            }
            assertSame(expected, holes, "seed " + seed);
        }
    }

}
