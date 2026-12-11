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
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Subclasses of the hash tables of the JDK with keys hashed by identity: the clones of the keys have other hash codes,
 * the clones of the tables find them.
 */
class HashSubclassesTest {

    /**
     * Hashed by identity.
     */
    static final class Node {

        final String name;

        Node(String name) {
            this.name = name;
        }

    }

    /**
     * A cache of the last two entries in the order of access.
     */
    static final class LruCache extends LinkedHashMap<Node, String> {

        private static final long serialVersionUID = 1L;

        LruCache() {
            super(16, 0.75f, true);
        }

        @Override
        protected boolean removeEldestEntry(Map.Entry<Node, String> eldest) {
            return size() > 2;
        }

    }

    private static <T> T clone(CloningMode mode, T original) {
        return Cloners.builder().mode(mode).build().clone(original);
    }

    private static void assertFindsKeys(CloningMode mode, Supplier<Map<Node, String>> factory) {
        Map<Node, String> original = factory.get();
        Node a = new Node("a");
        Node b = new Node("b");
        original.put(a, "A");
        original.put(b, "B");

        Object[] clone = clone(mode, new Object[] {original, a, b});
        @SuppressWarnings("unchecked")
        Map<Node, String> map = (Map<Node, String>) clone[0];

        Assertions.assertSame(original.getClass(), map.getClass());
        Assertions.assertEquals("A", map.get((Node) clone[1]));
        Assertions.assertEquals("B", map.get((Node) clone[2]));
        Assertions.assertNull(map.get(a));
        Assertions.assertEquals(2, map.size());
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void subclassOfHashMap(CloningMode mode) {
        assertFindsKeys(mode, () -> new HashMap<Node, String>() { });
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void subclassOfHashtable(CloningMode mode) {
        assertFindsKeys(mode, () -> new Hashtable<Node, String>() { });
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void subclassOfIdentityHashMap(CloningMode mode) {
        // the positions of a table of identity hash codes are random: several clones, so a lucky one does not pass
        for (int k = 0; k < 10; k++) {
            assertFindsKeys(mode, () -> new IdentityHashMap<Node, String>() { });
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void setOfSubclassOfIdentityHashMap(CloningMode mode) {
        Set<Node> original = Collections.newSetFromMap(new IdentityHashMap<Node, Boolean>() { });
        Node a = new Node("a");
        original.add(a);

        Object[] clone = clone(mode, new Object[] {original, a});
        @SuppressWarnings("unchecked")
        Set<Node> set = (Set<Node>) clone[0];

        Assertions.assertTrue(set.contains((Node) clone[1]));
        Assertions.assertFalse(set.add((Node) clone[1]));
        Assertions.assertEquals(1, set.size());
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void subclassOfConcurrentHashMap(CloningMode mode) {
        assertFindsKeys(mode, () -> new ConcurrentHashMap<Node, String>() { });
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void cacheInTheOrderOfAccess(CloningMode mode) {
        LruCache original = new LruCache();
        Node a = new Node("a");
        Node b = new Node("b");
        original.put(a, "A");
        original.put(b, "B");
        original.get(a);

        Object[] clone = clone(mode, new Object[] {original, a, b});
        LruCache cache = (LruCache) clone[0];

        Assertions.assertEquals(Arrays.asList("b", "a"), names(cache.keySet()));
        Assertions.assertEquals("B", cache.get((Node) clone[2]));
        Assertions.assertEquals(Arrays.asList("a", "b"), names(cache.keySet()));
        cache.put(new Node("c"), "C");
        Assertions.assertEquals(Arrays.asList("b", "c"), names(cache.keySet()));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void subclassOfHashSet(CloningMode mode) {
        Set<Node> original = new HashSet<Node>() { };
        Node a = new Node("a");
        original.add(a);

        Object[] clone = clone(mode, new Object[] {original, a});
        @SuppressWarnings("unchecked")
        Set<Node> set = (Set<Node>) clone[0];

        Assertions.assertTrue(set.contains((Node) clone[1]));
        Assertions.assertFalse(set.contains(a));
    }

    private static List<String> names(Iterable<Node> nodes) {
        List<String> names = new ArrayList<>();
        for (Node node : nodes) {
            names.add(node.name);
        }
        return names;
    }

    /**
     * A map which refuses changes after it is filled.
     */
    static final class FrozenMap<K, V> extends HashMap<K, V> {

        private static final long serialVersionUID = 1L;

        private boolean frozen;

        FrozenMap<K, V> freeze() {
            frozen = true;
            return this;
        }

        @Override
        public V put(K key, V value) {
            if (frozen) {
                throw new UnsupportedOperationException("frozen");
            }
            return super.put(key, value);
        }

        @Override
        public void clear() {
            if (frozen) {
                throw new UnsupportedOperationException("frozen");
            }
            super.clear();
        }

    }

    @Test
    void subclassWhichRefusesToBeRebuiltIsNamed() {
        FrozenMap<Node, String> original = new FrozenMap<>();
        for (int k = 0; k < 20; k++) {
            original.put(new Node("key " + k), "value " + k);
        }
        original.freeze();

        ClonerException e = Assertions.assertThrows(ClonerException.class, () -> Cloners.clone(original));

        Assertions.assertTrue(e.getMessage().contains(FrozenMap.class.getName()), e.getMessage());
        Assertions.assertTrue(e.getMessage().contains("hash codes"), e.getMessage());
        Assertions.assertInstanceOf(UnsupportedOperationException.class, e.getCause());
    }

}
