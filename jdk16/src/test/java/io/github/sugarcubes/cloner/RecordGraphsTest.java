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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Random graphs of records, immutable lists and mutable objects: the constructors of the records check that everything
 * they reference is complete, on both sides of the depth from which the objects created from values are created without
 * recursion; the time grows with the size of the graph, not faster.
 */
class RecordGraphsTest {

    /**
     * {@code AbstractCopyContext.MAX_CREATION_DEPTH}.
     */
    private static final int DEPTH = 64;

    private static final int GRAPHS = 2000;

    private static final int THREADS = 3;

    /**
     * For a copy which takes milliseconds.
     */
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    /**
     * Copied by its fields.
     */
    static final class Node {

        Object first;

        Object second;

    }

    /**
     * Copied by its fields, which are final.
     */
    static final class FinalNode {

        final Object first;

        final Object second;

        FinalNode(Object first, Object second) {
            this.first = first;
            this.second = second;
        }

    }

    /**
     * A constructor met an object which is not complete.
     */
    static final class IncompleteException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        IncompleteException(Object holder) {
            super("Incomplete " + holder.getClass().getName());
        }

    }

    /**
     * The constructors check their components in a graph without cycles only.
     */
    private static final ThreadLocal<Boolean> CHECKED = ThreadLocal.withInitial(() -> false);

    record One(Object value) {

        One {
            check(this, value);
        }

    }

    record Two(Object first, Object second) {

        Two {
            check(this, first);
            check(this, second);
        }

    }

    private static void check(Object holder, Object component) {
        if (!CHECKED.get()) {
            return;
        }
        if (component == null) {
            throw new IncompleteException(holder);
        }
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Object> queue = new ArrayDeque<>(List.of(component));
        for (Object object; (object = queue.poll()) != null; ) {
            if (seen.add(object)) {
                for (Object reference : references(object)) {
                    if (reference == null) {
                        throw new IncompleteException(object);
                    }
                    queue.add(reference);
                }
            }
        }
    }

    /**
     * No object of a graph is without references, but the numbers: a container without elements is not filled yet.
     */
    private static Collection<?> references(Object object) {
        if (object instanceof Node node) {
            return Arrays.asList(node.first, node.second);
        }
        if (object instanceof FinalNode node) {
            return Arrays.asList(node.first, node.second);
        }
        if (object instanceof One one) {
            return Collections.singletonList(one.value);
        }
        if (object instanceof Two two) {
            return Arrays.asList(two.first, two.second);
        }
        if (object instanceof Object[] array) {
            return Arrays.asList(array);
        }
        if (object instanceof Integer) {
            return List.of();
        }
        Collection<?> elements = object instanceof Map<?, ?> map ? map.values() : (Collection<?>) object;
        return elements.isEmpty() ? Collections.singletonList(null) : elements;
    }

    /**
     * Creates a graph whose every object references objects created before it, mostly the last ones.
     */
    private static Object graph(Random random, boolean cyclic) {
        List<Object> all = new ArrayList<>(List.of(1));
        List<Node> nodes = new ArrayList<>();
        int near = 1 + random.nextInt(6);
        int kinds = 4 + random.nextInt(5);
        Supplier<Object> any = () -> all.get(random.nextInt(4) == 0 ? random.nextInt(all.size())
            : Math.max(0, all.size() - 1 - random.nextInt(near)));
        for (int size = 5 + random.nextInt(100); size > 0; size--) {
            all.add(switch (random.nextInt(kinds)) {
                case 0 -> new One(any.get());
                case 1 -> new Two(any.get(), any.get());
                case 2 -> new ArrayList<>(List.of(any.get(), any.get()));
                case 3 -> {
                    Node node = new Node();
                    node.first = any.get();
                    node.second = any.get();
                    nodes.add(node);
                    yield node;
                }
                case 4 -> List.of(any.get(), any.get());
                case 5 -> new Object[] {any.get(), any.get()};
                case 6 -> new FinalNode(any.get(), any.get());
                case 7 -> new LinkedHashMap<>(Map.of(size, any.get()));
                default -> throw new IllegalStateException();
            });
        }
        for (int k = 1 + random.nextInt(4); cyclic && !nodes.isEmpty() && k > 0; k--) {
            nodes.get(random.nextInt(nodes.size())).second = all.get(all.size() - 1 - random.nextInt(near));
        }
        return all.get(all.size() - 1);
    }

    private static void assertSameShape(Object original, Object clone, String name) {
        Map<Object, Object> clones = new IdentityHashMap<>();
        Deque<Object[]> queue = new ArrayDeque<>();
        queue.add(new Object[] {original, clone});
        for (Object[] pair; (pair = queue.poll()) != null; ) {
            Assertions.assertNotNull(pair[1], name);
            Assertions.assertSame(pair[0].getClass(), pair[1].getClass(), name);
            Object known = pair[0] instanceof Integer ? pair[1] : clones.put(pair[0], pair[1]);
            if (known != null) {
                Assertions.assertTrue(known == pair[1], name);
                continue;
            }
            List<?> originals = List.copyOf(references(pair[0]));
            List<Object> copies = new ArrayList<>(references(pair[1]));
            Assertions.assertEquals(originals.size(), copies.size(), name);
            for (int k = 0; k < originals.size(); k++) {
                queue.add(new Object[] {originals.get(k), copies.get(k)});
            }
        }
    }

    private static Object nested(Object graph, int depth) {
        Object result = graph;
        for (int k = 0; k < depth; k++) {
            result = new One(result);
        }
        return result;
    }

    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void constructorsGetCompleteComponentsAtAnyDepth(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).build();
        for (int seed = 0; seed < GRAPHS; seed++) {
            for (int depth : new int[] {0, DEPTH - 1, DEPTH, DEPTH + 6}) {
                String name = "seed " + seed + ", depth " + depth;
                Object original = nested(graph(new Random(seed), false), depth);
                CHECKED.set(true);
                Object clone;
                try {
                    clone = Assertions.assertDoesNotThrow(() -> cloner.clone(original), name);
                }
                finally {
                    CHECKED.remove();
                }
                assertSameShape(original, clone, name);
            }
        }
    }

    /**
     * Every cycle of these graphs has an object copied by its fields: none is refused, whatever the order.
     */
    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void cycleThroughAnObjectCopiedByItsFieldsIsClonedAtAnyDepth(CloningMode mode) {
        for (Cloner cloner : cloners(mode)) {
            for (int seed = 0; seed < GRAPHS; seed++) {
                for (int depth : new int[] {0, DEPTH - 1, DEPTH, DEPTH + 6}) {
                    String name = "seed " + seed + ", depth " + depth;
                    Object original = nested(graph(new Random(seed), true), depth);
                    Object clone = Assertions.assertDoesNotThrow(() -> cloner.clone(original), name);
                    assertSameShape(original, clone, name);
                }
            }
        }
    }

    /**
     * The threads meet the same objects at different depths: one creates them by recursion, another one without it, and
     * they wait for each other.
     */
    @Test
    void graphSharedByADeepAndAFlatPartIsClonedByManyThreads() {
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        try {
            Cloner cloner = Cloners.builder().executor(executor).build();
            for (int seed = 0; seed < GRAPHS; seed++) {
                Object graph = graph(new Random(seed), seed % 2 == 0);
                Object[] original = {nested(graph, DEPTH + 6), new Object[] {graph}, nested(graph, DEPTH)};
                String name = "seed " + seed;
                Object clone = Assertions.assertTimeoutPreemptively(TIMEOUT, () -> cloner.clone(original), name);
                assertSameShape(original, clone, name);
            }
        }
        finally {
            executor.shutdownNow();
        }
    }

    /**
     * Validates its component.
     */
    record Filled(Node node) {

        Filled {
            if (node.first == null) {
                throw new IncompleteException(node);
            }
        }

    }

    /**
     * A thread which creates records beyond the depth waits for the nodes which another thread is filling, and that one
     * for the records which the first one has started and left.
     */
    @Test
    void recordBeyondTheDepthGetsAnObjectFilledByAnotherThread() {
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        try {
            Cloner cloner = Cloners.builder().executor(executor).build();
            List<Object> records = new ArrayList<>();
            List<Object> nodes = new ArrayList<>();
            for (int k = 0; k < 100; k++) {
                One shared = new One(new ArrayList<>(List.of(k)));
                Node node = new Node();
                node.first = new One(shared);
                node.second = k;
                records.add(shared);
                records.add(new Filled(node));
                nodes.add(node);
                One between = new One(shared);
                records.add(new One(between));
                nodes.add(between);
            }
            Object[] original = {nodes, new Object[] {nested(records, DEPTH + 6)}, new Object[] {nodes}};
            for (int run = 0; run < 200; run++) {
                Object[] clone = Assertions.assertTimeoutPreemptively(TIMEOUT, () -> cloner.clone(original));
                Assertions.assertEquals(nodes.size(), ((List<?>) clone[0]).size());
            }
        }
        finally {
            executor.shutdownNow();
        }
    }

    /**
     * Returns the cloners of a mode, one per traversal in the sequential mode.
     */
    private static List<Cloner> cloners(CloningMode mode) {
        if (mode != CloningMode.SEQUENTIAL) {
            return List.of(Cloners.builder().mode(mode).build());
        }
        return Stream.of(TraversalAlgorithm.values())
            .map(traversal -> (Cloner) Cloners.builder().traversalAlgorithm(traversal).build()).toList();
    }

    /**
     * An order whose lines reference it, and groups of the same lines in immutable collections.
     */
    static final class Order {

        List<Object> first = new ArrayList<>();

        List<Object> second = new ArrayList<>();

    }

    record Line(Order order, String product) {
    }

    /**
     * Copied by its fields.
     */
    static final class LineGroup {

        final Object lines;

        LineGroup(Object lines) {
            this.lines = lines;
        }

    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void recordsWithAParentAreClonedWithTheImmutableCollectionsOfThem(CloningMode mode) {
        List<Function<List<Line>, Object>> kinds = List.of(List::copyOf, Set::copyOf, lines -> lines.stream().toList(),
            lines -> Optional.of(lines.get(0)), lines -> Map.of("a", lines.get(0), "b", lines.get(1)),
            lines -> new Two(lines.get(1), lines.get(0)), lines -> List.of(Optional.of(List.of(lines.get(1)))),
            lines -> (Supplier<Object>) () -> lines.get(0));
        for (Cloner cloner : cloners(mode)) {
            for (int kind = 0; kind < kinds.size(); kind++) {
                for (boolean linesFirst : new boolean[] {true, false}) {
                    for (int depth : new int[] {0, DEPTH + 6}) {
                        Order order = new Order();
                        List<Line> lines = List.of(new Line(order, "a"), new Line(order, "b"), new Line(order, "c"));
                        (linesFirst ? order.first : order.second).addAll(lines);
                        List<Object> groups = linesFirst ? order.second : order.first;
                        groups.add(new LineGroup(kinds.get(kind).apply(lines.subList(0, 2))));
                        groups.add(new LineGroup(kinds.get(kind).apply(lines.subList(1, 3))));
                        String name = "kind " + kind + ", lines first " + linesFirst + ", depth " + depth;

                        // the parallel mode depends on the timing
                        for (int k = mode == CloningMode.PARALLEL ? 50 : 1; k > 0; k--) {
                            Object clone = Assertions.assertTimeoutPreemptively(TIMEOUT,
                                () -> cloner.clone(nested(order, depth)), name);
                            while (clone instanceof One one) {
                                clone = one.value();
                            }
                            Order cloned = (Order) clone;
                            List<Object> clonedLines = linesFirst ? cloned.first : cloned.second;
                            List<Object> clonedGroups = linesFirst ? cloned.second : cloned.first;
                            Assertions.assertEquals(3, clonedLines.size(), name);
                            for (Object line : clonedLines) {
                                Assertions.assertSame(cloned, ((Line) line).order(), name);
                            }
                            Assertions.assertEquals(2, clonedGroups.size(), name);
                            for (int group = 0; group < 2; group++) {
                                assertHoldsLines(((LineGroup) clonedGroups.get(group)).lines, clonedLines, group, name);
                            }
                        }
                    }
                }
            }
        }
    }

    private static void assertHoldsLines(Object holder, List<Object> lines, int group, String name) {
        Object first = lines.get(group);
        Object second = lines.get(group + 1);
        if (holder instanceof Optional<?> optional) {
            Assertions.assertSame(first, optional.orElseThrow(), name);
        }
        else if (holder instanceof Map<?, ?> map) {
            Assertions.assertSame(first, map.get("a"), name);
            Assertions.assertSame(second, map.get("b"), name);
        }
        else if (holder instanceof Two two) {
            Assertions.assertSame(second, two.first(), name);
            Assertions.assertSame(first, two.second(), name);
        }
        else if (holder instanceof Set<?> set) {
            Assertions.assertEquals(2, set.size(), name);
            Set<Object> identities = Collections.newSetFromMap(new IdentityHashMap<>());
            identities.addAll(set);
            Assertions.assertTrue(identities.contains(first) && identities.contains(second), name);
        }
        else if (holder instanceof List<?> list && list.size() == 1) {
            Assertions.assertSame(second, ((List<?>) ((Optional<?>) list.get(0)).orElseThrow()).get(0), name);
        }
        else if (holder instanceof List<?> list) {
            Assertions.assertSame(first, list.get(0), name);
            Assertions.assertSame(second, list.get(1), name);
        }
        else {
            // the lambda captures the list of the lines
            Assertions.assertSame(first, ((Supplier<?>) holder).get(), name);
        }
    }

    /**
     * A record whose parts reference it, below several mutable objects.
     */
    record Dept(String name, Map<String, List<Emp>> staff) {
    }

    record Emp(String name, Dept dept) {
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void recordInACycleBelowSeveralMutableObjectsIsCloned(CloningMode mode) {
        for (Cloner cloner : cloners(mode)) {
            Dept dept = new Dept("d", new HashMap<>());
            for (String team : List.of("x", "y")) {
                dept.staff().put(team, new ArrayList<>(List.of(new Emp(team + 1, dept), new Emp(team + 2, dept))));
            }

            Dept clone = cloner.clone(dept);

            Assertions.assertEquals(Set.of("x", "y"), clone.staff().keySet());
            clone.staff().forEach((team, staff) -> {
                Assertions.assertEquals(List.of(team + 1, team + 2), staff.stream().map(Emp::name).toList());
                staff.forEach(emp -> Assertions.assertSame(clone, emp.dept()));
            });
        }
    }

    /**
     * Copied by a copier which creates it from its value.
     */
    static final class Box {

        Object value;

        Box(Object value) {
            this.value = value;
        }

    }

    /**
     * No object of the cycle can be created first.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void cycleWithoutAnObjectWhichIsCreatedFirstIsReported(CloningMode mode) {
        ObjectCopier<Box> copier = (original, context) -> context.register(new Box(context.copy(original.value)));
        Cloner cloner = Cloners.builder().mode(mode).copier(Box.class, copier).build();
        for (int length : new int[] {1, 2, 10, DEPTH + 6}) {
            Box box = new Box(null);
            box.value = nested(box, length);
            for (Object original : new Object[] {box, new Object[] {"x", box}, nested(box, DEPTH + 6),
                new Object[] {box.value, nested(box, 3)}}) {
                // reported, not waited for by the threads of the parallel mode
                ClonerException e = Assertions.assertTimeoutPreemptively(TIMEOUT,
                    () -> Assertions.assertThrows(ClonerException.class, () -> cloner.clone(original)));
                Assertions.assertTrue(e.getMessage().contains("part of a reference cycle"), e::toString);
            }
        }
    }

    /**
     * A part of a list, an item and what it references, and the holder of the list.
     */
    record Tag(String name) {
    }

    /**
     * Copied by its fields.
     */
    static final class Item {

        Tag tag;

    }

    /**
     * Reads the tags of its items.
     */
    record Group(List<Object> members, String tags) {

        Group(List<Object> members) {
            this(members, null);
        }

        Group {
            StringBuilder text = new StringBuilder();
            for (Object member : members) {
                text.append(member instanceof Item item ? item.tag.name() : "-");
            }
            tags = text.toString();
        }

    }

    record Link(Object head, Link tail) {
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void componentCompletedAfterItWasCopiedIsCompleteWithWhatItReferences(CloningMode mode) {
        for (int length : new int[] {10, DEPTH, DEPTH + 1, DEPTH + 2, 100}) {
            Tag tag = new Tag("t");
            Item item = new Item();
            item.tag = tag;
            Group group = new Group(new ArrayList<>(List.of(item, new Tag("other"))));
            Link chain = new Link(new ArrayList<>(List.of(tag, group)), null);
            for (int k = 1; k < length; k++) {
                chain = new Link("x", chain);
            }

            Link clone = Cloners.builder().mode(mode).build().clone(chain);

            while (clone.tail() != null) {
                clone = clone.tail();
            }
            Assertions.assertEquals("t-", ((Group) ((List<?>) clone.head()).get(1)).tags(), "length " + length);
        }
    }

    /**
     * Creates a graph of equal parts of a few random objects, which reference each other, the holder of the parts and
     * the list of the parts.
     */
    private static Object parts(int seed, int count) {
        Node holder = new Node();
        List<Object> list = new ArrayList<>();
        holder.first = list;
        holder.second = holder;
        int size = 1 + new Random(seed).nextInt(4);
        for (int part = 0; part < count; part++) {
            Random random = new Random(seed);
            List<Object> objects = new ArrayList<>(List.of(holder, list));
            Supplier<Object> any = () -> objects.get(random.nextInt(objects.size()));
            Node node = new Node();
            node.first = holder;
            objects.add(node);
            for (int k = 0; k < size; k++) {
                Object target = any.get();
                objects.add(switch (random.nextInt(6)) {
                    case 0 -> new One(target);
                    case 1 -> new Two(target, any.get());
                    case 2 -> new ArrayList<>(Arrays.asList(target));
                    case 3 -> List.of(target);
                    case 4 -> new Object[] {target};
                    case 5 -> (Supplier<Object>) () -> target;
                    default -> throw new IllegalStateException();
                });
            }
            node.second = objects.get(objects.size() - 1);
            list.add(objects.get(2 + random.nextInt(objects.size() - 2)));
        }
        return holder;
    }

    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void timeGrowsWithTheSizeOfTheGraph(CloningMode mode) {
        List<TraversalAlgorithm> traversals = mode == CloningMode.SEQUENTIAL ? List.of(TraversalAlgorithm.values())
            : List.of(TraversalAlgorithm.DEPTH_FIRST);
        for (TraversalAlgorithm traversal : traversals) {
            ReflectionClonerBuilder builder = Cloners.builder().mode(mode);
            if (mode == CloningMode.SEQUENTIAL) {
                builder.traversalAlgorithm(traversal);
            }
            Cloner cloner = builder.build();
            for (int seed = 0; seed < 100; seed++) {
                Object original = parts(seed, 4000);
                // a few milliseconds; if every record walked its holder again, seconds to hours
                Assertions.assertTimeoutPreemptively(Duration.ofSeconds(5), () -> cloner.clone(original),
                    traversal + ", seed " + seed);
            }
        }
    }

    /**
     * Every record references the next node and the record before it: all of them wait for each other in a chain until
     * the last node is created.
     */
    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void timeGrowsWithTheLengthOfAChainOfPostponedRecords(CloningMode mode) {
        // the recursive mode is limited by the stack
        int length = mode == CloningMode.SEQUENTIAL ? 20_000 : 200;
        List<Node> nodes = new ArrayList<>(List.of(new Node()));
        Object record = "x";
        for (int k = 0; k < length; k++) {
            Node node = nodes.get(k);
            Node next = new Node();
            nodes.add(next);
            record = new Two(next, record);
            node.first = record;
            node.second = new Object[] {next, k > 0 ? nodes.get(k - 1) : null};
        }
        Object[] original = {record, nodes.get(length), nodes.get(0)};
        for (Cloner cloner : cloners(mode)) {
            // tens of milliseconds; if every record followed the chain, tens of seconds
            Object[] clone = Assertions.assertTimeoutPreemptively(Duration.ofSeconds(5), () -> cloner.clone(original));

            Node node = (Node) clone[2];
            for (int k = 0; k < length; k++) {
                Node next = (Node) ((Object[]) node.second)[0];
                Assertions.assertSame(next, ((Two) node.first).first());
                node = next;
            }
            Assertions.assertSame(clone[1], node);
        }
    }

    /**
     * The threads wait for the records of each other, each of which waits for the list: the depth of the stack does not
     * depend on their number.
     */
    @Test
    void manyRecordsWithAParentAreClonedByManyThreads() {
        int count = 1000;
        Node root = new Node();
        List<Object> list = new ArrayList<>();
        root.first = list;
        Object previous = "x";
        for (int k = 0; k < count; k++) {
            Node node = new Node();
            node.first = new Two(root, node);
            node.second = new Two(previous, list);
            list.add(node);
            previous = node;
        }
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);
        try {
            Cloner cloner = Cloners.builder().executor(executor).build();

            Node clone = Assertions.assertTimeoutPreemptively(Duration.ofMinutes(2), () -> cloner.clone(root));

            List<?> nodes = (List<?>) clone.first;
            Assertions.assertEquals(count, nodes.size());
            Object before = "x";
            for (Object node : nodes) {
                Assertions.assertEquals(new Two(clone, node), ((Node) node).first);
                Assertions.assertSame(before, ((Two) ((Node) node).second).first());
                Assertions.assertSame(nodes, ((Two) ((Node) node).second).second());
                before = node;
            }
        }
        finally {
            executor.shutdownNow();
        }
    }

    /**
     * Two threads which wait have met records which they have not created yet, and each needs one of the other.
     */
    @Test
    void recordsMetByThreadsWhichWaitForEachOtherAreCloned() {
        Node order = new Node();
        Two line = new Two(order, 0);
        List<Object> groups = new ArrayList<>();
        order.first = new ArrayList<>(List.of(line));
        order.second = groups;
        List<Object> all = new ArrayList<>(List.of(line));
        for (int k = 0; k < 250; k++) {
            groups.add(k % 2 == 0 ? List.of(line, k) : new Two(order, line));
            all.add(new Two(order, k));
        }
        Cloner cloner = Cloners.builder().mode(CloningMode.PARALLEL).build();
        for (Object original : new Object[] {line, all}) {
            for (int run = 0; run < 20; run++) {
                // tenths of a second
                Object clone = Assertions.assertTimeoutPreemptively(TIMEOUT, () -> cloner.clone(original));
                assertSameShape(original, clone, "run " + run);
            }
        }
    }

    /**
     * Copied by a copier of the user.
     */
    static final class Snapshot {

        final Object value;

        Snapshot(Object value) {
            this.value = value;
        }

    }

    /**
     * A second phase waits for all the elements of a list: each of them created looked through the others.
     */
    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void copierOfTheUserGetsALongListOfRecordsInLinearTime(CloningMode mode) {
        List<Object> records = new ArrayList<>();
        for (int k = 0; k < 32_000; k++) {
            records.add(new One(new ArrayList<>(List.of(k))));
        }
        Object original = nested(new Snapshot(records), DEPTH + 6);
        Cloner cloner = Cloners.builder().mode(mode).copier(Snapshot.class, (ObjectCopier<Snapshot>)
            (snapshot, context) -> context.register(new Snapshot(context.copyComplete(snapshot.value)))).build();

        // tens of milliseconds, in quadratic time half a minute
        Assertions.assertTimeoutPreemptively(Duration.ofSeconds(5), () -> cloner.clone(original));
    }

    private static Object tree(int size, List<Object> nodes) {
        if (size == 0) {
            return null;
        }
        Object tree = new Two(tree((size - 1) / 2, nodes), tree(size / 2, nodes));
        nodes.add(tree);
        return tree;
    }

    /**
     * The elements of a list are created in another order than that of the list.
     */
    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void shuffledListOfTheNodesOfATreeIsClonedInLinearTime(CloningMode mode) {
        List<Object> nodes = new ArrayList<>();
        Object tree = tree(320_000, nodes);
        Collections.shuffle(nodes, new Random(1));
        Object original = nested(new Object[] {nodes, tree}, DEPTH + 6);
        Cloner cloner = Cloners.builder().mode(mode).build();

        // less than a second, in quadratic time ten
        Assertions.assertTimeoutPreemptively(Duration.ofSeconds(5), () -> cloner.clone(original));
    }

}
