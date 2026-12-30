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

import java.io.Serializable;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import io.github.sugarcubes.cloner.other.HiddenRecords;

/**
 * Canonical constructor of a record gets completely copied components.
 */
class RecordComponentsTest {

    record DefensiveCopy(List<String> items) {

        DefensiveCopy {
            items = new ArrayList<>(items);
        }

    }

    record DefensiveSetCopy(Set<String> names, Map<IdentityKey, String> byIdentity) {

        DefensiveSetCopy {
            names = new HashSet<>(names);
            byIdentity = new HashMap<>(byIdentity);
        }

    }

    /**
     * Key with identity hash code.
     */
    static final class IdentityKey {
    }

    record Validated(List<String> items) {

        Validated {
            if (items.isEmpty()) {
                throw new IllegalArgumentException("items must not be empty");
            }
        }

    }

    record Node(String name, List<Object> items) {
    }

    record CopyingNode(List<Object> items) {

        CopyingNode {
            items = new ArrayList<>(items);
        }

    }

    record ValidatedNode(List<Object> items) {

        ValidatedNode {
            if (items.isEmpty()) {
                throw new IllegalArgumentException("items must not be empty");
            }
        }

    }

    /**
     * An element copied by its fields: its clone is created first and filled later.
     */
    static final class Line {

        String product;

        int quantity;

        Line(String product, int quantity) {
            this.product = product;
            this.quantity = quantity;
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof Line line && product.equals(line.product) && quantity == line.quantity;
        }

        @Override
        public int hashCode() {
            return product.hashCode() * 31 + quantity;
        }

    }

    /**
     * Reads the elements of its component: they must be complete, not only the list.
     */
    record CheckedOrder(List<Line> lines) {

        CheckedOrder {
            for (Line line : lines) {
                if (line.product == null || line.quantity <= 0) {
                    throw new IllegalArgumentException("bad line");
                }
            }
        }

    }

    /**
     * Hashes the elements of its component.
     */
    record OrderSet(Set<Line> lines) {

        OrderSet {
            lines = Set.copyOf(lines);
        }

    }

    /**
     * A holder of the lines, which the record reads through.
     */
    static final class Lines {

        List<Line> list;

        Lines(List<Line> list) {
            this.list = list;
        }

    }

    record Total(Lines lines, int total) {

        Total(Lines lines) {
            this(lines, lines.list.stream().mapToInt(line -> line.quantity).sum());
        }

    }

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private static List<Line> lines() {
        return new ArrayList<>(List.of(new Line("b", 1), new Line("a", 2), new Line("c", 3)));
    }

    /**
     * A holder filled by its copier after the copier has registered the clone, by a task of the context.
     */
    static final class Bag {

        List<Object> items = new ArrayList<>(List.of(1, 2, 3));

    }

    record Packed(Bag bag) {

        Packed {
            if (bag.items == null || bag.items.size() != 3) {
                throw new IllegalStateException("the bag is not copied yet: " + bag.items);
            }
        }

    }

    /**
     * The work which a copier passes to the context by {@code thenInvoke()} is done before the constructor of the
     * record which reads the clone: in the parallel mode the thread which completes the components runs it itself.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void componentFilledByATaskOfItsCopierIsCompleteForTheConstructor(CloningMode mode) {
        ObjectCopier<Bag> copier = (original, context) -> {
            Bag clone = context.register(new Bag());
            clone.items = null;
            context.thenInvoke(() -> {
                clone.items = context.copy(original.items);
                return null;
            });
            return clone;
        };
        Cloner cloner = Cloners.builder().mode(mode).copier(Bag.class, copier).build();
        Packed original = new Packed(new Bag());

        // the parallel mode failed in most of the clones, not in every one
        for (int k = 0; k < 200; k++) {
            Packed clone = cloner.clone(original);
            Assertions.assertEquals(original.bag().items, clone.bag().items);
            Assertions.assertNotSame(original.bag().items, clone.bag().items);
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constructorReadsTheElementsOfAComponent(CloningMode mode) {
        CheckedOrder original = new CheckedOrder(lines());

        CheckedOrder clone = Cloners.builder().mode(mode).build().clone(original);

        Assertions.assertEquals(original.lines(), clone.lines());
        Assertions.assertNotSame(original.lines().get(0), clone.lines().get(0));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constructorHashesTheElementsOfAComponent(CloningMode mode) {
        OrderSet original = new OrderSet(new HashSet<>(lines()));

        OrderSet clone = Cloners.builder().mode(mode).build().clone(original);

        Assertions.assertEquals(original.lines(), clone.lines());
        Assertions.assertTrue(clone.lines().contains(new Line("a", 2)));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constructorReadsThroughAComponent(CloningMode mode) {
        Total original = new Total(new Lines(lines()));

        Total clone = Cloners.builder().mode(mode).build().clone(original);

        Assertions.assertEquals(6, clone.total());
        Assertions.assertEquals(original.lines().list, clone.lines().list);
    }

    @ParameterizedTest
    // in the parallel mode another thread may have completed the list while the lines are still being copied, see
    // jdk-types.md, "Records"
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void elementsCopiedBeforeTheRecordAreCompleteForItsConstructor(CloningMode mode) {
        List<Line> lines = lines();
        // the lines and their list are created before the record and filled later
        Object[] original = {lines, lines.get(0), new CheckedOrder(lines), new Total(new Lines(lines))};

        Object[] clone = Cloners.builder().mode(mode).build().clone(original);

        Assertions.assertSame(clone[0], ((CheckedOrder) clone[2]).lines());
        Assertions.assertSame(clone[1], ((CheckedOrder) clone[2]).lines().get(0));
        Assertions.assertEquals(6, ((Total) clone[3]).total());
    }

    /**
     * An element copied by its fields, which may refer to a record.
     */
    static final class Item {

        String product;

        int quantity;

        Object note;

        Item(String product, int quantity) {
            this.product = product;
            this.quantity = quantity;
        }

    }

    /**
     * Reads the elements of its component.
     */
    record CheckedItems(List<Item> items) {

        CheckedItems {
            for (Item item : items) {
                if (item.product == null || item.quantity <= 0) {
                    throw new IllegalArgumentException("An item is not filled");
                }
            }
        }

    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void elementsOfAComponentCompletedBeforeTheRecordAreCompleteForItsConstructor(CloningMode mode) {
        // the traversal is chosen in the sequential mode only
        TraversalAlgorithm[] traversals = mode == CloningMode.SEQUENTIAL ? TraversalAlgorithm.values()
            : new TraversalAlgorithm[] {null};
        for (TraversalAlgorithm traversal : traversals) {
            for (boolean listFirst : new boolean[] {true, false}) {
                String name = traversal + ", list first: " + listFirst;
                List<Item> items = new ArrayList<>(List.of(new Item("a", 1), new Item("b", 2), new Item("c", 3)));
                // the record is met through an object copied by its fields: the list may be copied and filled
                // before, its items created then and filled later
                Item holder = new Item("holder", 1);
                holder.note = new CheckedItems(items);
                Object[] original = listFirst ? new Object[] {items, holder} : new Object[] {holder, items};
                ReflectionClonerBuilder builder = Cloners.builder().mode(mode);
                if (traversal != null) {
                    builder.traversalAlgorithm(traversal);
                }

                Object[] clone = builder.build().clone(original);

                List<?> listClone = (List<?>) clone[listFirst ? 0 : 1];
                CheckedItems recordClone = (CheckedItems) ((Item) clone[listFirst ? 1 : 0]).note;
                Assertions.assertSame(listClone, recordClone.items(), name);
                Assertions.assertEquals("b", recordClone.items().get(1).product, name);
            }
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constructorWithDefensiveCopy(CloningMode mode) {
        DefensiveCopy original = new DefensiveCopy(List.of("a", "b"));

        DefensiveCopy clone = cloner(mode).clone(original);

        Assertions.assertEquals(List.of("a", "b"), clone.items());
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constructorWithDefensiveCopyOfHashContainers(CloningMode mode) {
        IdentityKey key = new IdentityKey();
        DefensiveSetCopy original = new DefensiveSetCopy(new HashSet<>(Set.of("a", "b")), new HashMap<>(Map.of(key, "c")));

        DefensiveSetCopy clone = cloner(mode).clone(original);

        Assertions.assertEquals(Set.of("a", "b"), clone.names());
        Assertions.assertEquals(List.of("c"), List.copyOf(clone.byIdentity().values()));
        IdentityKey clonedKey = clone.byIdentity().keySet().iterator().next();
        Assertions.assertNotSame(key, clonedKey);
        Assertions.assertEquals("c", clone.byIdentity().get(clonedKey));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constructorWithValidation(CloningMode mode) {
        Validated original = new Validated(new ArrayList<>(List.of("a")));

        Validated clone = cloner(mode).clone(original);

        Assertions.assertEquals(List.of("a"), clone.items());
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void recordInReferenceCycle(CloningMode mode) {
        Node original = new Node("a", new ArrayList<>());
        original.items().add("first");
        original.items().add(original);

        Node clone = cloner(mode).clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertNotSame(original.items(), clone.items());
        Assertions.assertEquals(2, clone.items().size());
        Assertions.assertEquals("first", clone.items().get(0));
        Assertions.assertSame(clone, clone.items().get(1));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void recordInReferenceCycleWithDefensiveCopyIsReported(CloningMode mode) {
        List<Object> items = new ArrayList<>();
        CopyingNode original = new CopyingNode(items);
        // the record keeps its own copy, so the cycle goes through it
        original.items().add(original);

        ClonerException error = Assertions.assertThrows(ClonerException.class, () -> cloner(mode).clone(original));

        Assertions.assertTrue(error.getMessage().contains("replaces the component 'items'"), error.getMessage());
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void recordInReferenceCycleWithValidationIsReported(CloningMode mode) {
        ValidatedNode original = new ValidatedNode(new ArrayList<>(List.of("first")));
        original.items().add(original);

        ClonerException error = Assertions.assertThrows(ClonerException.class, () -> cloner(mode).clone(original));

        Assertions.assertTrue(error.getMessage().contains("constructor fails"), error.getMessage());
        Assertions.assertInstanceOf(IllegalArgumentException.class, error.getCause());
    }

    @Test
    void sharedRecordInParallelBranches() {
        DefensiveCopy shared = new DefensiveCopy(List.of("a", "b"));
        List<List<Object>> original = branches(shared);

        List<List<Object>> clone = Assertions.assertTimeoutPreemptively(TIMEOUT,
            () -> cloner(CloningMode.PARALLEL).clone(original));

        Object sharedClone = clone.get(0).get(0);
        Assertions.assertEquals(List.of("a", "b"), ((DefensiveCopy) sharedClone).items());
        clone.forEach(branch -> Assertions.assertSame(sharedClone, branch.get(0)));
    }

    @Test
    void sharedRecordCycleInParallelBranches() {
        Node shared = new Node("a", new ArrayList<>());
        shared.items().add(shared);
        List<List<Object>> original = branches(shared);

        List<List<Object>> clone = Assertions.assertTimeoutPreemptively(TIMEOUT,
            () -> cloner(CloningMode.PARALLEL).clone(original));

        Node sharedClone = (Node) clone.get(0).get(0);
        Assertions.assertNotSame(shared, sharedClone);
        Assertions.assertSame(sharedClone, sharedClone.items().get(0));
        clone.forEach(branch -> Assertions.assertSame(sharedClone, branch.get(0)));
    }

    @Test
    void sharedRecordCycleWithDefensiveCopyInParallelBranchesDoesNotHang() {
        CopyingNode shared = new CopyingNode(new ArrayList<>());
        shared.items().add(shared);
        List<List<Object>> original = branches(shared);

        Assertions.assertTimeoutPreemptively(TIMEOUT,
            () -> Assertions.assertThrows(ClonerException.class, () -> cloner(CloningMode.PARALLEL).clone(original)));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void shallowRecordKeepsComponents(CloningMode mode) {
        Node original = new Node("a", new ArrayList<>(List.of("b")));

        Node clone = Cloners.builder().mode(mode).shallow(Node.class).build().clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertSame(original.items(), clone.items());
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void recordNotAccessibleFromCloner(CloningMode mode) {
        Object original = HiddenRecords.hidden("a", new ArrayList<>(List.of("b")));

        Object clone = cloner(mode).clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertEquals("a", HiddenRecords.name(clone));
        Assertions.assertEquals(List.of("b"), HiddenRecords.items(clone));
        Assertions.assertNotSame(HiddenRecords.items(original), HiddenRecords.items(clone));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void immutableListWithNulls(CloningMode mode) {
        List<String> original = Stream.of("a", null).toList();

        List<String> clone = cloner(mode).clone(original);

        Assertions.assertEquals(original, clone);
        Assertions.assertTrue(clone.contains(null));
    }

    private static List<List<Object>> branches(Object shared) {
        List<List<Object>> branches = new ArrayList<>();
        for (int k = 0; k < 200; k++) {
            branches.add(new ArrayList<>(Collections.singletonList(shared)));
        }
        return branches;
    }

    private static Cloner cloner(CloningMode mode) {
        return Cloners.builder().mode(mode).build();
    }

    record Numbers(int primitive, Integer boxed) {
    }

    static class NumbersByFields {

        int primitive = 1;

        Integer boxed = 1000;

    }

    interface NumbersSupplier extends Supplier<List<Object>>, Serializable {
    }

    record Pair(@FieldPolicy(CopyAction.CLEAR) Object first, Object second) {

    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void defaultActionOfComponentWinsOverAnnotationAndShallowMode(CloningMode mode) {
        Pair original = new Pair(new Object[] {"a"}, new Object[] {"b"});

        Pair clone = Cloners.builder().mode(mode)
            .fieldAction(Pair.class, "first", CopyAction.DEFAULT)
            .shallow(Pair.class)
            .build().clone(original);

        Assertions.assertNotNull(clone.first());
        Assertions.assertNotSame(original.first(), clone.first());
        Assertions.assertSame(original.second(), clone.second());
    }

    /**
     * The settings of the type of the box are not for a primitive value, in a record and in a lambda as in a class.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void settingsOfTheBoxDoNotTouchAPrimitiveComponent(CloningMode mode) {
        int primitive = 1;
        Integer boxed = 1000;
        NumbersSupplier lambda = () -> Arrays.asList(primitive, boxed);
        Map<UnaryOperator<ReflectionClonerBuilder>, List<Object>> expected = Map.of(
            builder -> builder.clone(1, 2), Arrays.asList(1, 1000),
            builder -> builder.copier(Integer.class, (ObjectCopier<Integer>) (value, context) -> context.register(-value)),
            Arrays.asList(1, -1000),
            builder -> builder.typeAction(Integer.class, CopyAction.CLEAR), Arrays.asList(1, null));

        expected.forEach((setting, values) -> {
            Cloner cloner = setting.apply(Cloners.builder().mode(mode)).build();

            Numbers numbers = cloner.clone(new Numbers(primitive, boxed));
            NumbersByFields byFields = cloner.clone(new NumbersByFields());

            Assertions.assertEquals(values, Arrays.asList(byFields.primitive, byFields.boxed));
            Assertions.assertEquals(values, Arrays.asList(numbers.primitive, numbers.boxed));
            Assertions.assertEquals(values, cloner.clone(lambda).get());
        });
    }

}
