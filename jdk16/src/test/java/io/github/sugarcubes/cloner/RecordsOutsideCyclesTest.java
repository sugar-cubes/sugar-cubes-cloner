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
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * A graph may have reference cycles, but the constructor of a record which is in none of them gets complete components:
 * it sees the same graph through them as the constructor of the original.
 */
class RecordsOutsideCyclesTest {

    /**
     * More than {@code AbstractCopyContext.MAX_CREATION_DEPTH}: beyond it the objects created from values are created
     * without recursion.
     */
    private static final int DEEP = 70;

    private static final int GRAPHS = 10_000;

    private static final int THREADS = 3;

    private static ExecutorService executor;

    @BeforeAll
    static void startThreads() {
        executor = Executors.newFixedThreadPool(THREADS);
    }

    @AfterAll
    static void stopThreads() {
        executor.shutdownNow();
    }

    static Stream<Named> cloners() {
        return Stream.of(new Named("depth first", Cloners.builder()),
            new Named("breadth first", Cloners.builder().traversalAlgorithm(TraversalAlgorithm.BREADTH_FIRST)),
            new Named("recursive", Cloners.builder().mode(CloningMode.RECURSIVE)),
            new Named("parallel", Cloners.builder().executor(executor)));
    }

    /**
     * A cloner which shares the witnesses.
     */
    static final class Named {

        private final String name;

        final Cloner cloner;

        Named(String name, ReflectionClonerBuilder builder) {
            this.name = name;
            this.cloner = builder.typeAction(Witness.class, CopyAction.ORIGINAL).build();
        }

        /**
         * The parallel mode depends on the timing.
         */
        int runs(int parallel) {
            return "parallel".equals(name) ? parallel : 1;
        }

        @Override
        public String toString() {
            return name;
        }

    }

    /**
     * Compares what the constructors of the clones see with what is reachable from the originals. Shared by the
     * originals and the clones.
     */
    static final class Witness {

        private final Map<Integer, String> expected = new HashMap<>();

        private final Queue<String> problems = new ConcurrentLinkedQueue<>();

        private volatile boolean active;

        void created(int id, Object... components) {
            if (!active) {
                return;
            }
            if (ThreadLocalRandom.current().nextInt(8) == 0) {
                // another order of the threads
                Thread.yield();
            }
            String complete = expected.get(id);
            if (complete != null) {
                String seen = shape(components);
                if (!complete.equals(seen)) {
                    problems.add("Record " + id + " has seen " + seen + ", expected " + complete);
                }
            }
        }

        /**
         * Clones the graph and checks what the constructors have seen, and the clone.
         */
        <T> T cloned(Named cloner, T graph, String name) {
            for (Object object : reachable(graph)) {
                if (object instanceof Pair record && record.witness() == this
                    && !reachable(record.components()).contains(record)) {
                    expected.put(record.id(), shape(record.components()));
                }
            }
            active = true;
            try {
                T clone = Assertions.assertDoesNotThrow(() -> cloner.cloner.clone(graph), name);
                Assertions.assertEquals(List.of(), List.copyOf(problems), name);
                Assertions.assertEquals(shape(graph), shape(clone), name);
                return clone;
            }
            finally {
                active = false;
            }
        }

    }

    /**
     * Tells the witness what its constructor sees.
     */
    record Pair(Witness witness, int id, Object first, Object second) {

        Pair {
            witness.created(id, first, second);
        }

        Object[] components() {
            return new Object[] {first, second};
        }

    }

    /**
     * Copied by its fields.
     */
    static final class Node {

        Object first;

        Object second;

        static Node of(Object first, Object second) {
            Node node = new Node();
            node.first = first;
            node.second = second;
            return node;
        }

    }

    private static List<?> references(Object object) {
        if (object instanceof Node node) {
            return Arrays.asList(node.first, node.second);
        }
        if (object instanceof Pair record) {
            return Arrays.asList(record.components());
        }
        if (object instanceof Object[] array) {
            return Arrays.asList(array);
        }
        if (object instanceof Optional<?> optional) {
            return Collections.singletonList(optional.orElse(null));
        }
        return object instanceof List<?> list ? new ArrayList<>(list) : List.of();
    }

    private static Set<Object> reachable(Object root) {
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        // a reference back to the start counts only if there is one
        Deque<Object> queue = new ArrayDeque<>();
        references(root).stream().filter(it -> it != null).forEach(queue::add);
        for (Object object; (object = queue.poll()) != null; ) {
            if (seen.add(object)) {
                references(object).stream().filter(it -> it != null).forEach(queue::add);
            }
        }
        return seen;
    }

    /**
     * Describes the graph: the objects in the order they are met breadth first, with the numbers of those they reference.
     */
    private static String shape(Object... roots) {
        Map<Object, Integer> numbers = new IdentityHashMap<>();
        Deque<Object> queue = new ArrayDeque<>();
        StringBuilder result = new StringBuilder();
        Consumer<Object> visit = object -> {
            if (object == null || object instanceof String) {
                result.append(object);
            }
            else {
                Integer known = numbers.putIfAbsent(object, numbers.size());
                result.append('#').append(numbers.get(object));
                if (known == null) {
                    queue.add(object);
                    result.append(object.getClass().getSimpleName());
                }
            }
            result.append(' ');
        };
        Arrays.asList(roots).forEach(visit);
        for (Object object; (object = queue.poll()) != null; ) {
            result.append("| ");
            references(object).forEach(visit);
        }
        return result.toString();
    }

    /**
     * The records around the graph, some of which reference its objects too, are not checked: it would take most of the
     * time.
     */
    private static Object[] nested(Object graph, int depth, Random random) {
        Witness witness = new Witness();
        List<Object> all = new ArrayList<>(reachable(graph));
        Object result = graph;
        for (int k = 0; k < depth; k++) {
            result = new Pair(witness, 0, result, random.nextInt(20) == 0 ? all.get(random.nextInt(all.size())) : "x");
        }
        // another thread starts in the middle of the graph
        return new Object[] {all.get(random.nextInt(all.size())), result, all.get(random.nextInt(all.size()))};
    }

    /**
     * Creates a graph: an object created from values references objects created before it, any other one also those
     * created later. In a half of the graphs most objects are in one chain.
     */
    private static Object graph(Witness witness, Random random) {
        int size = 5 + random.nextInt(random.nextInt(4) == 0 ? 100 : 25);
        List<Object> all = new ArrayList<>(List.of("leaf"));
        List<Runnable> later = new ArrayList<>();
        boolean chain = random.nextBoolean();
        int near = chain ? 6 : 1 + random.nextInt(4);
        Supplier<Object> before = () -> all.get(random.nextInt(4) == 0 ? random.nextInt(all.size())
            : Math.max(0, all.size() - 1 - random.nextInt(near)));
        for (int id = 0; id < size; id++) {
            Object first = chain && random.nextInt(8) > 0 ? all.get(id) : before.get();
            Object second = before.get();
            Supplier<Object> any = () -> random.nextInt(3) > 0 ? second : all.get(random.nextInt(all.size()));
            int length = random.nextInt(4);
            all.add(switch (random.nextInt(8)) {
                case 0, 1, 2 -> new Pair(witness, id, first, second);
                case 3 -> length == 0 ? List.of(first) : List.of(first, second, before.get());
                case 4 -> Optional.of(first);
                case 5 -> {
                    List<Object> list = new ArrayList<>();
                    later.add(() -> {
                        list.add(first);
                        IntStream.range(0, length).forEach(k -> list.add(any.get()));
                    });
                    yield list;
                }
                case 6 -> {
                    Object[] array = new Object[1 + length];
                    later.add(() -> Arrays.setAll(array, k -> k == 0 ? first : any.get()));
                    yield array;
                }
                default -> {
                    Node node = new Node();
                    later.add(() -> {
                        node.first = first;
                        node.second = any.get();
                    });
                    yield node;
                }
            });
        }
        later.forEach(Runnable::run);
        return new Object[] {all.get(size), before.get(), before.get()};
    }

    @ParameterizedTest
    @MethodSource("cloners")
    void randomGraphs(Named cloner) {
        for (int seed = 0; seed < GRAPHS; seed++) {
            for (int depth : new int[] {0, DEEP}) {
                Witness witness = new Witness();
                Random random = new Random(seed);
                Object graph = graph(witness, random);

                witness.cloned(cloner, nested(graph, depth, random), "seed " + seed + ", depth " + depth);
            }
        }
    }

    /**
     * The list is in a cycle with the immutable list and the line; the summary references them, nothing references it.
     */
    @ParameterizedTest
    @MethodSource("cloners")
    void summaryOfAnOrder(Named cloner) {
        Witness witness = new Witness();
        List<Object> order = new ArrayList<>();
        Pair line = new Pair(witness, 1, order, order);
        List<Object> batch = List.of(order, line);
        order.add(List.of(line, batch));

        witness.cloned(cloner, new ArrayList<>(List.of(batch, new Pair(witness, 2, line, "x"))), "order");
    }

    /**
     * The list which waits for the discount goes on when the discount is created, not when its creation is possible.
     */
    @ParameterizedTest
    @MethodSource("cloners")
    void reportOfAnOrderWithDiscounts(Named cloner) {
        Witness witness = new Witness();
        Node order = new Node();
        List<Object> items = new ArrayList<>();
        order.first = items;
        Pair line = new Pair(witness, 1, order, "x");
        items.add(line);
        items.add(new Pair(witness, 2, order, line));
        Pair report = new Pair(witness, 3, order, "x");

        witness.cloned(cloner, new Object[] {line, report}, "line first");
        witness.cloned(cloner, new Object[] {order, line, report}, "order first");
    }

    /**
     * The immutable list is postponed until the record in it is created, that one until the node exists.
     */
    @ParameterizedTest
    @MethodSource("cloners")
    void objectWaitingForAPostponedOne(Named cloner) {
        Witness witness = new Witness();
        Node node = new Node();
        List<Object> list = List.of(node, node);
        Pair pair = new Pair(witness, 1, node, list);
        node.second = new Pair(witness, 2, node, Optional.of(pair));

        witness.cloned(cloner, Node.of(pair, new Pair(witness, 3, list, "x")), "pair first");

        Node head = new Node();
        Node tail = new Node();
        Pair inner = new Pair(witness, 4, head, "x");
        Pair outer = new Pair(witness, 5, inner, "x");
        head.second = tail;
        tail.first = List.of(inner, outer, outer);
        tail.second = outer;

        witness.cloned(cloner, Node.of(outer, new Pair(witness, 6, inner, head)), "outer first");
    }

    /**
     * The record is postponed because of an object which another thread creates, while that one is creating an object of
     * the cycle.
     */
    @ParameterizedTest
    @MethodSource("cloners")
    void recordPostponedBecauseOfAnotherThread(Named cloner) {
        Witness witness = new Witness();
        List<Object> list = new ArrayList<>();
        Pair five = new Pair(witness, 1, list, "x");
        Pair three = new Pair(witness, 2, five, "x");
        Pair six = new Pair(witness, 3, List.of(five), "x");
        list.add(three);
        list.add(six);
        Object graph = new ArrayList<>(Arrays.asList(new ArrayList<>(List.of(new Pair(witness, 4, six, "x"))),
            new ArrayList<>(), three));

        for (int k = cloner.runs(5000); k > 0; k--) {
            witness.cloned(cloner, graph, "run " + k);
        }
    }

}
