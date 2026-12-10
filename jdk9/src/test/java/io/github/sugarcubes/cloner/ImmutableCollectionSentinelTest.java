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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Immutable collections of JDK 9+ keep a sentinel of their outer class: the clones use it, see the test of the
 * sentinels of the JDK in the module jdk8.
 */
class ImmutableCollectionSentinelTest {

    /**
     * Hashed by its state.
     */
    static final class Name {

        final String value;

        Name(String value) {
            this.value = value;
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof Name && ((Name) obj).value.equals(value);
        }

        @Override
        public int hashCode() {
            return value.hashCode();
        }

    }

    private static <T> T clone(CloningMode mode, T original) {
        return Cloners.builder().mode(mode).build().clone(original);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void immutableSetOfOneElementHashedByState(CloningMode mode) {
        Set<Name> clone = clone(mode, Set.of(new Name("a")));

        Assertions.assertEquals(1, clone.size());
        List<Name> elements = new ArrayList<>(clone);
        Assertions.assertEquals("a", elements.get(0).value);
        Assertions.assertTrue(clone.contains(new Name("a")));
    }

    /**
     * Hashed by identity.
     */
    static final class Node {
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void keysHashedByStateWhichHoldObjectsHashedByIdentity(CloningMode mode) {
        Node a = new Node();
        Node b = new Node();
        Node c = new Node();
        // a list is hashed by its elements, the nodes by identity
        Map<List<Node>, String> map = Map.of(List.of(a), "a", List.of(b), "b", List.of(c), "c");
        Set<List<Node>> set = Set.of(List.of(a), List.of(b), List.of(c));

        Object[] clone = clone(mode, new Object[] {map, set, a, b, c});
        @SuppressWarnings("unchecked")
        Map<List<Node>, String> mapClone = (Map<List<Node>, String>) clone[0];
        @SuppressWarnings("unchecked")
        Set<List<Node>> setClone = (Set<List<Node>>) clone[1];

        for (int k = 2; k < 5; k++) {
            List<Node> key = List.of((Node) clone[k]);
            Assertions.assertTrue(mapClone.containsKey(key), String.valueOf(k));
            Assertions.assertTrue(setClone.contains(key), String.valueOf(k));
        }
        Assertions.assertEquals("b", mapClone.get(List.of((Node) clone[3])));
    }

}
