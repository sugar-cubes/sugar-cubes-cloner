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
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * A constructor of a record reads a collection through a component, and the collection is shared with the rest of
 * the graph and copied before the record: the collection is complete for the constructor however its copier builds
 * the clone, from the elements or by the fields.
 */
class SharedCollectionComponentsTest {

    /**
     * Holds a collection.
     */
    static final class Box {

        Object value;

        Box(Object value) {
            this.value = value;
        }

    }

    /**
     * Reads the collection of its box.
     */
    record Seen(Box box, String text) {

        Seen(Box box) {
            this(box, null);
        }

        Seen {
            text = String.valueOf(box.value);
        }

    }

    /**
     * The collection, then a list which gets the record, then the box: depth-first, the box is completed before the
     * record, while the collection waits in the queue.
     */
    static final class Doc {

        Object value;

        List<Seen> seen = new ArrayList<>();

        Box box;

    }

    /**
     * A key hashed by its state.
     */
    record Key(String name) {
    }

    private static List<Supplier<Object>> collections() {
        List<Supplier<Object>> result = new ArrayList<>();
        result.add(() -> new TreeSet<>(List.of("a", "b", "c")));
        result.add(() -> new TreeMap<>(Map.of("a", 1, "b", 2)));
        result.add(() -> new PriorityQueue<>(List.of("a", "b", "c")));
        result.add(() -> Arrays.asList("a", "b", "c"));
        result.add(() -> Collections.unmodifiableList(new ArrayList<>(List.of("a", "b"))));
        result.add(() -> Collections.synchronizedList(new ArrayList<>(List.of("a", "b"))));
        result.add(() -> new ArrayList<>(List.of("a", "b", "c")).subList(1, 3));
        result.add(() -> new CopyOnWriteArrayList<>(List.of("a", "b")));
        result.add(() -> new HashMap<>(Map.of(new Key("a"), 1, new Key("b"), 2)));
        result.add(() -> new LinkedHashMap<>(Map.of(new Key("a"), List.of("x"))));
        result.add(() -> new ArrayList<>(List.of(new Key("a"), new Key("b"))));
        return result;
    }

    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void constructorSeesSharedCollectionComplete(CloningMode mode) {
        TraversalAlgorithm[] traversals = mode == CloningMode.SEQUENTIAL ? TraversalAlgorithm.values()
            : new TraversalAlgorithm[] {null};
        for (TraversalAlgorithm traversal : traversals) {
            Cloner cloner = cloner(mode, traversal);
            for (Supplier<Object> collection : collections()) {
                Doc doc = new Doc();
                doc.value = collection.get();
                doc.box = new Box(doc.value);
                doc.seen.add(new Seen(doc.box));
                String name = traversal + ", " + doc.value.getClass().getName();

                Doc docClone = cloner.clone(doc);

                Assertions.assertEquals(doc.seen.get(0).text(), docClone.seen.get(0).text(), name);
                Assertions.assertSame(docClone.box, docClone.seen.get(0).box(), name);

                Object value = collection.get();
                Object[] pair = {value, List.of(new Seen(new Box(value)))};

                Object[] pairClone = cloner.clone(pair);

                Assertions.assertEquals(((Seen) ((List<?>) pair[1]).get(0)).text(),
                    ((Seen) ((List<?>) pairClone[1]).get(0)).text(), name);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void defensiveCopyOfSharedListCopiedByFields(CloningMode mode) {
        record Names(Box box, List<String> names) {

            Names(Box box) {
                this(box, null);
            }

            Names {
                names = List.copyOf((List<String>) box.value);
            }

        }
        Doc doc = new Doc();
        doc.value = Arrays.asList("x", "y");
        doc.box = new Box(doc.value);
        Names names = new Names(doc.box);
        Object[] original = {doc, names};

        Object[] clone = cloner(mode, null).clone(original);

        Assertions.assertEquals(List.of("x", "y"), ((Names) clone[1]).names());
    }

    /**
     * A collection of the application which loads its elements when it is iterated, as a lazy collection of a
     * framework does: copied by its fields, it must not be iterated.
     */
    static final class Lazy extends AbstractList<String> {

        String state = "not loaded";

        @Override
        public String get(int index) {
            throw new IllegalStateException("not loaded");
        }

        @Override
        public int size() {
            throw new IllegalStateException("not loaded");
        }

        @Override
        public Iterator<String> iterator() {
            throw new IllegalStateException("not loaded");
        }

    }

    /**
     * Reads nothing of its target.
     */
    record Ref(Object target) {
    }

    /**
     * Holds a lazy collection.
     */
    static final class Entity {

        Lazy items = new Lazy();

        List<Ref> refs = new ArrayList<>();

        Box holder;

    }

    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void collectionOfApplicationIsNotIterated(CloningMode mode) {
        TraversalAlgorithm[] traversals = mode == CloningMode.SEQUENTIAL ? TraversalAlgorithm.values()
            : new TraversalAlgorithm[] {null};
        for (TraversalAlgorithm traversal : traversals) {
            Entity entity = new Entity();
            entity.holder = new Box(entity.items);
            entity.refs.add(new Ref(entity.holder));

            Entity clone = cloner(mode, traversal).clone(entity);

            Assertions.assertSame(clone.holder, clone.refs.get(0).target(), String.valueOf(traversal));
            Assertions.assertSame(clone.items, clone.holder.value, String.valueOf(traversal));
            Assertions.assertEquals("not loaded", clone.items.state, String.valueOf(traversal));
        }
    }

    /**
     * An order whose lines reference it back, with other objects.
     */
    static final class Order {

        List<Box> attributes = new ArrayList<>();

        List<Line> lines = new ArrayList<>();

    }

    record Line(Order order, int number) {
    }

    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void recordsReferencingTheirParentDoNotWalkItsGraphAgain(CloningMode mode) {
        Order order = new Order();
        for (int k = 0; k < 10000; k++) {
            order.attributes.add(new Box("a" + k));
            order.lines.add(new Line(order, k));
        }
        Cloner cloner = cloner(mode, null);

        // every line walked the attributes again: about 15 s
        Order clone = Assertions.assertTimeout(Duration.ofSeconds(3), () -> cloner.clone(order));

        Assertions.assertSame(clone, clone.lines.get(9999).order());
        Assertions.assertEquals("a9999", clone.attributes.get(9999).value);
    }

    /**
     * A node whose children reference it back through records.
     */
    static final class Node {

        Object ref;

        List<Node> children = new ArrayList<>();

    }

    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void recordsInCyclesThroughTheirParentDoNotWalkItsGraphAgain(CloningMode mode) {
        Node root = new Node();
        for (int k = 0; k < 10000; k++) {
            Node child = new Node();
            child.ref = new Ref(root);
            root.children.add(child);
        }
        Cloner cloner = cloner(mode, null);

        // every record walked the children again: about 10 s
        Node clone = Assertions.assertTimeout(Duration.ofSeconds(3), () -> cloner.clone(root));

        Assertions.assertSame(clone, ((Ref) clone.children.get(9999).ref).target());
    }

    private static Cloner cloner(CloningMode mode, TraversalAlgorithm traversal) {
        ReflectionClonerBuilder builder = Cloners.builder().mode(mode);
        if (traversal != null) {
            builder.traversalAlgorithm(traversal);
        }
        return builder.build();
    }

}
