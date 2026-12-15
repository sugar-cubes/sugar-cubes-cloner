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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.Vector;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Tests of views and iterators copied with their containers: they check the counter of modifications of the
 * container, which the rebuilt clone must have.
 *
 * @author Maxim Butov
 */
class ModificationCountersTest {

    private static List<Integer> numbers() {
        return Arrays.asList(1, 2, 3, 4);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void subListOfCopiedList(CloningMode mode) {
        // the original is modified more times than the clone, which is filled at once
        List<Integer> list = new ArrayList<>();
        numbers().forEach(list::add);
        List<Integer> original = list.subList(1, 3);

        List<Integer> clone = Cloners.builder().mode(mode).build().clone(original);

        clone.add(9);
        Assertions.assertEquals(Arrays.asList(2, 3, 9), clone);
        Assertions.assertEquals(Arrays.asList(2, 3), original);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void iteratorsInProgress(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).build();
        // array lists are rebuilt in the same order, the others are copied by their fields
        List<Collection<Integer>> collections = Arrays.asList(new ArrayList<>(numbers()), new Vector<>(numbers()),
            new TreeSet<>(numbers()), new PriorityQueue<>(numbers()), map(new TreeMap<>()).keySet());

        for (Collection<Integer> collection : collections) {
            Iterator<Integer> original = collection.iterator();
            original.next();

            Iterator<Integer> clone = cloner.clone(original);

            Assertions.assertEquals(original.next(), clone.next(), collection.getClass().getName());
        }
    }

    /**
     * An iterator of a linked list, a deque or a hash table keeps a position in the structure of the original, and
     * the clone of the collection is built again from its elements: such an iterator is not copied.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void iteratorsOfRebuiltCollectionsAreRefused(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).build();
        Hashtable<Integer, Integer> table = new Hashtable<>(map(new HashMap<>()));
        List<Object> iterators = Arrays.asList(new LinkedList<>(numbers()).iterator(),
            new LinkedList<>(numbers()).listIterator(2), new LinkedList<>(numbers()).descendingIterator(),
            new ArrayDeque<>(numbers()).iterator(), new ArrayDeque<>(numbers()).descendingIterator(),
            new HashSet<>(numbers()).iterator(), new LinkedHashSet<>(numbers()).iterator(),
            map(new HashMap<>()).keySet().iterator(), map(new HashMap<>()).entrySet().iterator(),
            map(new LinkedHashMap<>()).values().iterator(), table.elements(), table.keySet().iterator(),
            map(new ConcurrentHashMap<>()).values().iterator(), map(new IdentityHashMap<>()).keySet().iterator(),
            new LinkedList<>(numbers()).spliterator(), new HashSet<>(numbers()).spliterator());

        for (Object iterator : iterators) {
            UncopyableObjectException e = Assertions.assertThrows(UncopyableObjectException.class,
                () -> cloner.clone(iterator), iterator.getClass().getName());
            Assertions.assertTrue(e.getMessage().contains(
                "an iterator of a linked list, a deque, a hash table or an immutable set or map"), e.getMessage());
        }
    }

    /**
     * The collections themselves are copied as before, and so is an object which holds a collection and an iterator
     * of a kind which is right in the clone.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void iteratorCopiedWithItsArrayListWorksOnTheClone(CloningMode mode) {
        List<Integer> list = new ArrayList<>(numbers());
        Iterator<Integer> iterator = list.iterator();
        iterator.next();

        Object[] clone = Cloners.builder().mode(mode).build().clone(new Object[] {list, iterator});
        @SuppressWarnings("unchecked")
        Iterator<Integer> cloned = (Iterator<Integer>) clone[1];
        cloned.remove();

        Assertions.assertEquals(Arrays.asList(2, 3, 4), clone[0]);
        Assertions.assertEquals(numbers(), list);
        Assertions.assertEquals(2, cloned.next());
    }

    private static Map<Integer, Integer> map(Map<Integer, Integer> map) {
        numbers().forEach(number -> map.put(number, number));
        return map;
    }

}
