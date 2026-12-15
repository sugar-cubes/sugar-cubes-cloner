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

import java.lang.reflect.Method;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.Currency;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Spliterator;
import java.util.TreeMap;
import java.util.concurrent.ArrayBlockingQueue;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Default copying of JDK types: immutable objects and objects of the running JVM are shared, some types are cloned.
 */
class JdkDefaultsTest {

    static class Holder {

        Locale locale = Locale.GERMANY;
        Currency currency = Currency.getInstance("EUR");
        Charset charset = StandardCharsets.UTF_8;
        Path path = Paths.get("/tmp");
        ZoneId zone = ZoneId.of("Europe/Berlin");
        List<Object> emptyList = Collections.emptyList();
        Comparator<String> comparator = String.CASE_INSENSITIVE_ORDER;
        ClassLoader classLoader = getClass().getClassLoader();
        Module module = getClass().getModule();
        Method method;
        Date date = new Date(42);
        BitSet bits = new BitSet();

        Holder() throws NoSuchMethodException {
            method = Object.class.getMethod("toString");
            bits.set(3);
        }

    }

    @Test
    void sharedAndClonedJdkObjects() throws Exception {
        Holder original = new Holder();

        Holder clone = Cloners.defaults().clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertSame(original.locale, clone.locale);
        Assertions.assertSame(original.currency, clone.currency);
        Assertions.assertSame(original.charset, clone.charset);
        Assertions.assertSame(original.path, clone.path);
        Assertions.assertSame(original.zone, clone.zone);
        Assertions.assertSame(original.emptyList, clone.emptyList);
        Assertions.assertSame(original.comparator, clone.comparator);
        Assertions.assertSame(original.classLoader, clone.classLoader);
        Assertions.assertSame(original.module, clone.module);
        Assertions.assertSame(original.method, clone.method);
        Assertions.assertNotSame(original.date, clone.date);
        Assertions.assertEquals(original.date, clone.date);
        Assertions.assertNotSame(original.bits, clone.bits);
        Assertions.assertEquals(original.bits, clone.bits);
    }

    @Test
    void customRulesOverrideDefaults() throws Exception {
        Date custom = new Date(1);
        Cloner cloner = Cloners.builder()
            .typeAction(Locale.class, CopyAction.CLEAR)
            .copier(Date.class, (original, context) -> context.register(custom))
            .build();

        Holder clone = cloner.clone(new Holder());

        Assertions.assertNull(clone.locale);
        Assertions.assertSame(custom, clone.date);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void emptySortedCollectionsAreShared(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).build();
        List<Object> original = new ArrayList<>(Arrays.asList(Collections.emptyNavigableMap(),
            Collections.emptyNavigableSet(), Collections.emptySortedMap(), Collections.emptySortedSet(),
            Collections.unmodifiableNavigableMap(new TreeMap<>(Collections.singletonMap("a", 1)))));

        List<Object> clone = cloner.clone(original);

        Assertions.assertNotSame(original, clone);
        for (int i = 0; i < 4; i++) {
            Assertions.assertSame(original.get(i), clone.get(i));
            Assertions.assertSame(original.get(i), cloner.clone(original.get(i)));
        }
        // other unmodifiable wrappers are copied
        Assertions.assertNotSame(original.get(4), clone.get(4));
        Assertions.assertEquals(original.get(4), clone.get(4));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void queueWithAnUnfinishedIteratorIsCloned(CloningMode mode) {
        ArrayBlockingQueue<Integer> original = new ArrayBlockingQueue<>(8, false, Arrays.asList(1, 2, 3));
        // the queue keeps a weak list of its iterators until they are finished or collected
        for (Integer element : original) {
            if (element == 2) {
                break;
            }
        }

        ArrayBlockingQueue<Integer> clone = Cloners.builder().mode(mode).build().clone(original);

        Assertions.assertEquals(Arrays.asList(1, 2, 3), new ArrayList<>(clone));
        Assertions.assertEquals(1, clone.poll());
        clone.add(4);
        Assertions.assertEquals(Arrays.asList(2, 3, 4), new ArrayList<>(clone));
        Assertions.assertEquals(Arrays.asList(1, 2, 3), new ArrayList<>(original));
    }

    @Test
    void iteratorOfABlockingQueueIsNotCopied() {
        ArrayBlockingQueue<Integer> queue = new ArrayBlockingQueue<>(8, false, Arrays.asList(1, 2, 3));
        Iterator<Integer> iterator = queue.iterator();
        iterator.next();

        // the copy would fail later: the clone of the queue does not know it
        Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(new Object[] {queue, iterator}));
    }


    @Test
    void iteratorsOfImmutableSetsAndMapsAreNotCopied() {
        Set<Object> set = Set.of(new Object(), new Object(), new Object(), new Object());
        Map<Object, Integer> map = Map.of(new Object(), 1, new Object(), 2, new Object(), 3);
        Iterator<Object> setIterator = set.iterator();
        setIterator.next();
        Iterator<Map.Entry<Object, Integer>> entries = map.entrySet().iterator();
        entries.next();

        // the clone of the collection is built again: the index of its table is another one, the copy skipped and
        // repeated elements
        Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(new Object[] {set, setIterator}));
        Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(new Object[] {map, entries}));
        // a spliterator takes the iterator when it starts
        Spliterator<Object> spliterator = set.spliterator();
        spliterator.tryAdvance(element -> { });
        Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(new Object[] {set, spliterator}));
    }

}
