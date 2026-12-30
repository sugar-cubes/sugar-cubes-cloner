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

import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;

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
    @EnumSource(CloningMode.class)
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
    @EnumSource(CloningMode.class)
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
    @EnumSource(CloningMode.class)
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
     * A node whose children reference it back through records, with a list of tags which is in no cycle.
     */
    static final class Node {

        List<Node> children = new ArrayList<>();

        Object ref;

        List<String> tags = new ArrayList<>();

    }

    /**
     * Reads the tags of the node it references.
     */
    record Parent(Node node, int tags) {

        Parent(Node node) {
            this(node, -1);
        }

        Parent {
            // in the recursive mode the node is being filled up the stack
            tags = node.tags != null ? node.tags.size() : -1;
        }

    }

    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void recordsInCyclesThroughTheirParentDoNotWalkItsGraphAgain(CloningMode mode) {
        TraversalAlgorithm[] traversals = mode == CloningMode.SEQUENTIAL ? TraversalAlgorithm.values()
            : new TraversalAlgorithm[] {null};
        for (TraversalAlgorithm traversal : traversals) {
            Node root = new Node();
            root.tags.addAll(List.of("a", "b", "c"));
            for (int k = 0; k < 10000; k++) {
                Node child = new Node();
                child.ref = new Parent(root);
                root.children.add(child);
            }
            Cloner cloner = cloner(mode, traversal);

            // every record walked all the children again: about 150 s
            Node clone = Assertions.assertTimeout(Duration.ofSeconds(3), () -> cloner.clone(root));

            for (Node child : clone.children) {
                Parent parent = (Parent) child.ref;
                Assertions.assertSame(clone, parent.node(), String.valueOf(traversal));
                if (mode == CloningMode.SEQUENTIAL) {
                    // the node is complete, its tags are in no cycle with the record: complete for every constructor
                    Assertions.assertEquals(3, parent.tags(), String.valueOf(traversal));
                }
            }
        }
    }

    /**
     * Copies itself, its list by the context.
     */
    static final class Money implements Copyable<Money> {

        List<String> parts = new ArrayList<>(List.of("10", "EUR"));

        @Override
        public Money copy(CopyContext context) {
            Money clone = context.register(new Money());
            try {
                clone.parts = context.copy(parts);
            }
            catch (ClonerException e) {
                throw e;
            }
            catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return clone;
        }

    }

    /**
     * Copied by a custom two-phase copier.
     */
    static final class Price {

        List<String> parts = new ArrayList<>(List.of("10", "EUR"));

    }

    /**
     * Reads the parts of its total.
     */
    record Total(Object total, String seen) {

        Total(Object total) {
            this(total, null);
        }

        Total {
            seen = String.valueOf(total instanceof Money money ? money.parts : ((Price) total).parts);
        }

    }

    /**
     * The total, then the records which read it.
     */
    static final class Invoice {

        Object total;

        List<Total> totals = new ArrayList<>();

    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectOfACopierOfTheUserIsCompleteForTheConstructor(CloningMode mode) {
        TraversalAlgorithm[] traversals = mode == CloningMode.SEQUENTIAL ? TraversalAlgorithm.values()
            : new TraversalAlgorithm[] {null};
        for (TraversalAlgorithm traversal : traversals) {
            ReflectionClonerBuilder builder = Cloners.builder().mode(mode)
                .copier(Price.class, new TwoPhaseObjectCopier<Price>() {

                    @Override
                    public Price allocate(Price original) {
                        return new Price();
                    }

                    @Override
                    public void deepCopy(Price original, Price clone, CopyContext context) throws Exception {
                        clone.parts = context.copy(original.parts);
                    }

                });
            if (traversal != null) {
                builder.traversalAlgorithm(traversal);
            }
            Cloner cloner = builder.build();
            for (Object total : new Object[] {new Money(), new Price()}) {
                Invoice invoice = new Invoice();
                invoice.total = total;
                invoice.totals.add(new Total(total));

                Invoice clone = cloner.clone(invoice);

                Assertions.assertEquals("[10, EUR]", clone.totals.get(0).seen(), traversal + ", " + total.getClass());
            }
        }
    }

    private static Cloner cloner(CloningMode mode, TraversalAlgorithm traversal) {
        ReflectionClonerBuilder builder = Cloners.builder().mode(mode);
        if (traversal != null) {
            builder.traversalAlgorithm(traversal);
        }
        return builder.build();
    }

    /**
     * An element of a bag, copied by its fields.
     */
    static final class Coin {

        String name;

        Coin(String name) {
            this.name = name;
        }

    }

    /**
     * Copied by a copier of the user, its coins one by one: the engine does not know the list.
     */
    static class Bag {

        final List<Coin> coins = new ArrayList<>();

    }

    /**
     * Copies itself, its coins one by one.
     */
    static final class CopyableBag extends Bag implements Copyable<CopyableBag> {

        @Override
        public CopyableBag copy(CopyContext context) {
            CopyableBag clone = context.register(new CopyableBag());
            for (Coin coin : coins) {
                clone.coins.add(ClonerExceptionUtils.replaceException(() -> context.copy(coin)));
            }
            return clone;
        }

    }

    /**
     * Reads the coins of its bag.
     */
    record View(Bag bag, String names) {

        View(Bag bag) {
            this(bag, null);
        }

        View {
            names = bag.coins.stream().map(coin -> coin.name).toList().toString();
        }

    }

    private static List<ObjectCopier<Bag>> bagCopiers() {
        ObjectCopier<Bag> singlePhase = (original, context) -> {
            Bag clone = context.register(new Bag());
            for (Coin coin : original.coins) {
                clone.coins.add(context.copy(coin));
            }
            return clone;
        };
        ObjectCopier<Bag> twoPhase = new TwoPhaseObjectCopier<>() {

            @Override
            public Bag allocate(Bag original) {
                return new Bag();
            }

            @Override
            public void deepCopy(Bag original, Bag clone, CopyContext context) throws Exception {
                for (Coin coin : original.coins) {
                    clone.coins.add(context.copy(coin));
                }
            }

        };
        return List.of(singlePhase, twoPhase);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectsWhichACopierOfTheUserAsksForAreCompleteForTheConstructor(CloningMode mode) {
        TraversalAlgorithm[] traversals = mode == CloningMode.SEQUENTIAL ? TraversalAlgorithm.values()
            : new TraversalAlgorithm[] {null};
        for (TraversalAlgorithm traversal : traversals) {
            for (ObjectCopier<Bag> copier : bagCopiers()) {
                for (Bag bag : List.of(new Bag(), new CopyableBag())) {
                    bag.coins.add(new Coin("a"));
                    bag.coins.add(new Coin("b"));
                    ReflectionClonerBuilder builder = Cloners.builder().mode(mode).copier(Bag.class, copier);
                    if (traversal != null) {
                        builder.traversalAlgorithm(traversal);
                    }

                    Object[] clone = builder.build().clone(new Object[] {bag, new View(bag)});

                    Assertions.assertSame(clone[0], ((View) clone[1]).bag());
                    Assertions.assertEquals("[a, b]", ((View) clone[1]).names(), traversal + ", " + bag.getClass());
                }
            }
        }
    }

}
