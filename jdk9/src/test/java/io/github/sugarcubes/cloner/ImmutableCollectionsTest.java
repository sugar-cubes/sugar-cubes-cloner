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

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;

/**
 * Tests of the cloning of immutable collections created with {@link List#of(Object[])}, {@link Set#of(Object[])}
 * and {@link Map#of(Object, Object)}.
 *
 * @author Maxim Butov
 */
public class ImmutableCollectionsTest {

    <T> void testEmptyCollectionClone(T original) {
        T clone = Cloners.defaults().clone(original);
        assertThat(clone, sameInstance(original));
    }

    <T> void testImmutableCollectionClone(T original) {
        T clone = Cloners.defaults().clone(original);
        assertThat(clone, not(sameInstance(original)));
        assertThat(clone, equalTo(original));
    }

    @Test
    void testImmutableCollections() {
        testEmptyCollectionClone(List.of());
        testImmutableCollectionClone(List.of(1));
        testImmutableCollectionClone(List.of(1, 2));
        testEmptyCollectionClone(Set.of());
        testImmutableCollectionClone(Set.of(1));
        testImmutableCollectionClone(Set.of(1, 2));
        testEmptyCollectionClone(Map.of());
        testImmutableCollectionClone(Map.of(1, 2));
    }

    @Test
    void copiesCollectionsOfDifferentSizesOfOneClass() {
        List<Object> original = List.of(List.of(1, 2, 3), List.of(1, 2, 3, 4, 5), Set.of(1, 2, 3),
            Set.of(1, 2, 3, 4, 5), Map.of(1, 1, 2, 2, 3, 3), Map.of(1, 1, 2, 2, 3, 3, 4, 4, 5, 5));
        assertThat(Cloners.builder().build().clone(original), equalTo(original));
        Cloner cloner = Cloners.builder().build();
        assertThat(cloner.clone(List.of(1, 2, 3)), equalTo(List.of(1, 2, 3)));
        assertThat(cloner.clone(List.of(1, 2, 3, 4, 5)), equalTo(List.of(1, 2, 3, 4, 5)));
    }

    /**
     * The elements are not listed again for every reference to the collection: it would take a minute.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    @SuppressWarnings("unchecked")
    void bigCollectionsMayBeSharedByManyObjects(CloningMode mode) {
        Set<Integer> set = Set.of(IntStream.range(0, 100_000).boxed().toArray(Integer[]::new));
        Map<Integer, Integer> map = Map.ofEntries(set.stream().map(key -> Map.entry(key, key)).toArray(Map.Entry[]::new));
        Object[] original = new Object[200_000];
        for (int k = 0; k < original.length; k += 2) {
            original[k] = set;
            original[k + 1] = map;
        }
        Cloner cloner = Cloners.builder().mode(mode).build();

        Object[] clone = Assertions.assertTimeoutPreemptively(Duration.ofSeconds(20), () -> cloner.clone(original));

        assertThat(clone[0], not(sameInstance(set)));
        assertThat(clone[0], equalTo(set));
        assertThat(clone[1], equalTo(map));
        for (int k = 0; k < clone.length; k++) {
            Assertions.assertSame(clone[k % 2], clone[k]);
        }
    }

}
