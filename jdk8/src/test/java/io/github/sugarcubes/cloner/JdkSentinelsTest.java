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

import java.beans.Expression;
import java.net.Proxy;
import java.time.chrono.JapaneseDate;
import java.time.chrono.JapaneseEra;
import java.time.temporal.TemporalField;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Objects of the JDK compared by identity, held in static fields of its classes (sentinels, canonical instances): the
 * clones use them, so they must be shared. The clones are used, not only compared.
 */
class JdkSentinelsTest {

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

    static final class Holder {

        Object value;

        Holder(Object value) {
            this.value = value;
        }

    }

    private static <T> T clone(CloningMode mode, T original) {
        return Cloners.builder().mode(mode).build().clone(original);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void treeSetRemoves(CloningMode mode) {
        TreeSet<String> clone = clone(mode, new TreeSet<>(Arrays.asList("a", "b")));

        Assertions.assertTrue(clone.remove("a"));
        Assertions.assertEquals(Collections.singleton("b"), clone);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void subclassOfHashSetRemoves(CloningMode mode) {
        Set<Name> original = new HashSet<Name>() { };
        original.add(new Name("a"));

        Set<Name> clone = clone(mode, original);

        Assertions.assertTrue(clone.remove(new Name("a")));
        Assertions.assertTrue(clone.isEmpty());
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void subclassOfEnumMapReturnsNull(CloningMode mode) {
        EnumMap<TimeUnit, String> original = new EnumMap<TimeUnit, String>(TimeUnit.class) { };
        original.put(TimeUnit.SECONDS, null);

        EnumMap<TimeUnit, String> clone = clone(mode, original);

        Assertions.assertTrue(clone.containsKey(TimeUnit.SECONDS));
        Assertions.assertNull(clone.get(TimeUnit.SECONDS));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void subclassOfIdentityHashMapFindsNullKey(CloningMode mode) {
        Map<Object, String> original = new IdentityHashMap<Object, String>() { };
        original.put(null, "null");

        Map<Object, String> clone = clone(mode, original);

        Assertions.assertEquals("null", clone.get(null));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void canonicalObjectsAreShared(CloningMode mode) {
        Comparator<Object> reverse = Collections.reverseOrder();
        Object[] original = {Proxy.NO_PROXY, ProcessBuilder.Redirect.INHERIT, ProcessBuilder.Redirect.PIPE, reverse,
            JapaneseEra.HEISEI};

        Object[] clone = clone(mode, original);

        for (int k = 0; k < original.length; k++) {
            Assertions.assertSame(original[k], clone[k], String.valueOf(original[k]));
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void canonicalObjectsInFieldsAreShared(CloningMode mode) {
        JapaneseDate date = JapaneseDate.of(JapaneseEra.HEISEI, 30, 1, 1);
        Holder original = new Holder(new Object[] {new Holder(Proxy.NO_PROXY), date});

        Object[] clone = (Object[]) clone(mode, original).value;

        Assertions.assertSame(Proxy.NO_PROXY, ((Holder) clone[0]).value);
        Assertions.assertSame(JapaneseEra.HEISEI, ((JapaneseDate) clone[1]).getEra());
        Assertions.assertEquals(date, clone[1]);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void japaneseCalendarKeepsItsEra(CloningMode mode) {
        Calendar original = Calendar.getInstance(new Locale("ja", "JP", "JP"));
        original.set(Calendar.HOUR_OF_DAY, 5);
        original.get(Calendar.ERA);

        Calendar clone = clone(mode, original);
        clone.set(Calendar.HOUR_OF_DAY, 6);
        clone.set(Calendar.MINUTE, 1);

        Assertions.assertEquals(original.get(Calendar.ERA), clone.get(Calendar.ERA));
        Assertions.assertEquals(original.get(Calendar.YEAR), clone.get(Calendar.YEAR));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void concurrentSkipListMapViews(CloningMode mode) {
        ConcurrentSkipListMap<String, Integer> original = new ConcurrentSkipListMap<>();
        original.put("a", 1);
        original.put("b", 2);

        ConcurrentSkipListMap<String, Integer> clone = clone(mode, original);
        NavigableMap<String, Integer> descending = clone.descendingMap();

        Assertions.assertEquals(Arrays.asList("b", "a"), new ArrayList<>(descending.keySet()));
        Assertions.assertEquals(Integer.valueOf(1), clone.remove("a"));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void throwableAcceptsSuppressed(CloningMode mode) {
        IllegalStateException original = new IllegalStateException("original");

        IllegalStateException clone = clone(mode, original);
        clone.addSuppressed(new IllegalArgumentException("suppressed"));

        Assertions.assertEquals(1, clone.getSuppressed().length);
        Assertions.assertTrue(Objects.equals(original.getMessage(), clone.getMessage()));
    }

    /**
     * Reaches the map of a tree set, through the iterator, before the set.
     */
    static final class Cursor {

        final Iterator<String> position;

        final TreeSet<String> names;

        Cursor(TreeSet<String> names) {
            this.names = names;
            this.position = names.iterator();
        }

    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void treeSetReachedAfterItsMapRemoves(CloningMode mode) {
        Cursor original = new Cursor(new TreeSet<>(Arrays.asList("a", "b")));

        // the traversal is a setting of the sequential mode
        TraversalAlgorithm[] traversals = mode == CloningMode.SEQUENTIAL ? TraversalAlgorithm.values()
            : new TraversalAlgorithm[] {null};
        for (TraversalAlgorithm traversal : traversals) {
            ReflectionClonerBuilder builder = Cloners.builder().mode(mode);
            Cursor clone = (traversal != null ? builder.traversalAlgorithm(traversal) : builder).build().clone(original);

            Assertions.assertEquals("a", clone.position.next());
            Assertions.assertTrue(clone.names.remove("b"), String.valueOf(traversal));
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void fieldsOfWeekFieldsAreShared(CloningMode mode) {
        WeekFields week = WeekFields.of(Locale.US);
        Map<TemporalField, String> original = new HashMap<>();
        original.put(week.dayOfWeek(), "day");
        original.put(week.weekOfYear(), "week");

        Map<TemporalField, String> clone = clone(mode, original);

        Assertions.assertEquals("day", clone.get(week.dayOfWeek()));
        Assertions.assertEquals("week", clone.get(WeekFields.of(Locale.US).weekOfYear()));
        Assertions.assertSame(week, clone(mode, new Object[] {week})[0]);
    }

    /**
     * The iterator of JDK 8 marks the state before the first element by a sentinel of another class.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void iteratedStreamStarts(CloningMode mode) {
        Stream<Integer> clone = clone(mode, Stream.iterate(1, x -> x + 1));

        Assertions.assertEquals(Arrays.asList(1, 2, 3), clone.limit(3).collect(Collectors.toList()));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void iteratorOfIteratedStreamStarts(CloningMode mode) {
        Iterator<Integer> clone = clone(mode, Stream.iterate(1, x -> x + 1).iterator());

        Assertions.assertEquals(Integer.valueOf(1), clone.next());
        Assertions.assertEquals(Integer.valueOf(2), clone.next());
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void iteratorOfIteratedStreamGoesOn(CloningMode mode) {
        Iterator<Integer> original = Stream.iterate(1, x -> x + 1).iterator();
        original.next();
        original.next();

        Iterator<Integer> clone = clone(mode, original);

        Assertions.assertEquals(Integer.valueOf(3), clone.next());
        Assertions.assertEquals(Integer.valueOf(4), clone.next());
        Assertions.assertEquals(Integer.valueOf(3), original.next());
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void iteratedIntStreamStarts(CloningMode mode) {
        IntStream clone = clone(mode, IntStream.iterate(1, x -> x + 1));

        Assertions.assertArrayEquals(new int[] {1, 2, 3}, clone.limit(3).toArray());
    }

    /**
     * The sentinel of a value which is not known yet is in a static field which is not final.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void expressionIsEvaluated(CloningMode mode) throws Exception {
        Expression original = new Expression("text", "length", new Object[0]);

        Expression clone = clone(mode, original);
        Expression held = (Expression) clone(mode, new Holder(original)).value;

        Assertions.assertTrue(clone.toString().startsWith("<unbound>"), clone.toString());
        Assertions.assertEquals(4, clone.getValue());
        Assertions.assertEquals(4, held.getValue());
        Assertions.assertTrue(original.toString().startsWith("<unbound>"), original.toString());
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void evaluatedExpressionKeepsItsValue(CloningMode mode) throws Exception {
        Expression original = new Expression("text", "toCharArray", new Object[0]);
        char[] value = (char[]) original.getValue();

        char[] clone = (char[]) clone(mode, original).getValue();

        Assertions.assertArrayEquals(value, clone);
        Assertions.assertNotSame(value, clone);
    }

}
