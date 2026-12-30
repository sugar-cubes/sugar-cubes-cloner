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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;

/**
 * Graphs deeper than the stack of a thread. Objects created from values nested in each other (records, immutable
 * collections, capturing lambdas) are created without recursion beyond a depth, in every mode; the levels which a
 * mode still copies by recursion end in a {@link ClonerException}, not in a raw {@link StackOverflowError}, and the
 * cloner works afterwards.
 *
 * @author Maxim Butov
 */
class DeepGraphTest {

    private static final int DEPTH = 200_000;

    /**
     * A list of records: every record is created by its constructor from the copied tail.
     */
    record Cons(Object head, Cons tail) {
    }

    /**
     * A record which checks its tail, as a constructor which reads its components.
     */
    record Checked(int value, Checked tail) {

        Checked {
            if (tail != null && tail.value() != value - 1) {
                throw new IllegalArgumentException("The tail of " + value + " is " + tail.value());
            }
        }

    }

    /**
     * A list of objects copied by their fields.
     */
    static final class Node {

        Node next;

    }

    /**
     * An object copied by its fields, which refers to a record.
     */
    static final class Holder {

        Object value;

    }

    private static Cons chain(int depth) {
        Cons chain = null;
        for (int k = 0; k < depth; k++) {
            chain = new Cons(k, chain);
        }
        return chain;
    }

    private static int length(Cons chain) {
        int length = 0;
        for (Cons cons = chain; cons != null; cons = cons.tail()) {
            length++;
        }
        return length;
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void chainOfRecordsDeeperThanTheStackIsCloned(CloningMode mode) {
        Cons chain = chain(DEPTH);

        Cons clone = Cloners.builder().mode(mode).build().clone(chain);

        assertThat(clone, not(sameInstance(chain)));
        assertThat(length(clone), is(DEPTH));
        assertThat(clone.head(), is(DEPTH - 1));
        assertThat(clone.tail().tail().head(), is(DEPTH - 3));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void recordsDeepInTheChainGetTheirComponentsComplete(CloningMode mode) {
        Checked chain = null;
        for (int k = 0; k < DEPTH; k++) {
            chain = new Checked(k, chain);
        }

        Checked clone = Cloners.builder().mode(mode).build().clone(chain);

        assertThat(clone.value(), is(DEPTH - 1));
        assertThat(clone.tail().value(), is(DEPTH - 2));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void nestedImmutableListsDeeperThanTheStackAreCloned(CloningMode mode) {
        List<Object> nested = List.of();
        for (int k = 0; k < DEPTH; k++) {
            nested = List.of(k, nested);
        }

        List<Object> clone = Cloners.builder().mode(mode).build().clone(nested);

        int depth = 0;
        for (List<?> list = clone; !list.isEmpty(); list = (List<?>) list.get(1)) {
            depth++;
        }
        assertThat(depth, is(DEPTH));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void chainOfLambdasIsCloned(CloningMode mode) {
        // a chain the clone can still call: every lambda calls the one it captures
        int depth = 2_000;
        IntSupplier chain = () -> 0;
        for (int k = 0; k < depth; k++) {
            IntSupplier previous = chain;
            chain = () -> previous.getAsInt() + 1;
        }

        IntSupplier clone = Cloners.builder().mode(mode).build().clone(chain);

        assertThat(clone, not(sameInstance(chain)));
        assertThat(clone.getAsInt(), is(depth));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void cycleThroughAChainOfRecordsIsCloned(CloningMode mode) {
        Holder holder = new Holder();
        Cons chain = new Cons(holder, null);
        for (int k = 0; k < 1_000; k++) {
            chain = new Cons(k, chain);
        }
        // the deepest record refers back to the first one, through an object copied by its fields, which the
        // record keeps as it is: the object is completed after the first record is created
        holder.value = chain;

        Cons clone = Cloners.builder().mode(mode).build().clone(chain);

        Cons last = clone;
        while (last.tail() != null) {
            last = last.tail();
        }
        assertThat(((Holder) last.head()).value, sameInstance(clone));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void chainAlternatingRecordsAndListsDeeperThanTheStackIsCloned(CloningMode mode) {
        Cons chain = null;
        for (int k = 0; k < DEPTH; k++) {
            // a record, whose head is a list copied by its second phase, whose element is the next record
            chain = new Cons(new ArrayList<>(List.of(k, chain == null ? List.of() : chain)), null);
        }

        Cons clone = Cloners.builder().mode(mode).build().clone(chain);

        int depth = 0;
        for (Object next = clone; next instanceof Cons cons; next = ((List<?>) cons.head()).get(1)) {
            assertThat(((List<?>) cons.head()).get(0), is(DEPTH - 1 - depth));
            depth++;
        }
        assertThat(depth, is(DEPTH));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void chainAlternatingRecordsAndObjectsCopiedByFieldsIsCloned(CloningMode mode) {
        Cons chain = null;
        for (int k = 0; k < DEPTH; k++) {
            // a record, whose head is an object copied by its fields, which refers to the next record
            Holder holder = new Holder();
            holder.value = chain;
            chain = new Cons(holder, null);
        }

        Cons clone = Cloners.builder().mode(mode).build().clone(chain);

        int depth = 0;
        for (Object next = clone; next instanceof Cons cons; next = ((Holder) cons.head()).value) {
            depth++;
        }
        assertThat(depth, is(DEPTH));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void chainOfObjectsIsLimitedByTheStackInTheRecursiveModeOnly(CloningMode mode) {
        Node chain = null;
        for (int k = 0; k < DEPTH; k++) {
            Node node = new Node();
            node.next = chain;
            chain = node;
        }
        Cloner cloner = Cloners.builder().mode(mode).build();
        Node deep = chain;

        if (mode == CloningMode.RECURSIVE) {
            ClonerException e = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(deep));
            assertThat(e.getCause(), instanceOf(StackOverflowError.class));
        }
        else {
            int length = 0;
            for (Node node = cloner.clone(deep); node != null; node = node.next) {
                length++;
            }
            assertThat(length, is(DEPTH));
        }
    }


    /**
     * Records the list it gets.
     */
    record Reader(List<Object> list, String seen) {

        Reader(List<Object> list) {
            this(list, null);
        }

        Reader {
            seen = String.valueOf(list);
        }

    }

    record Leaf(String name) {
    }

    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void listBelowAListWaitingForARecordIsCompleteBeyondTheDepth(CloningMode mode) {
        // the traversal is chosen in the sequential mode only
        TraversalAlgorithm[] traversals = mode == CloningMode.SEQUENTIAL ? TraversalAlgorithm.values()
            : new TraversalAlgorithm[] {null};
        for (TraversalAlgorithm traversal : traversals) {
            ReflectionClonerBuilder builder = Cloners.builder().mode(mode);
            if (traversal != null) {
                builder.traversalAlgorithm(traversal);
            }
            Cloner cloner = builder.build();
            for (int depth : new int[] {10, 63, 64, 65, 200}) {
                // the list in the middle gives its record to the driver beyond the depth and waits for it; the list
                // below it was allocated by its second phase and must be filled before the reader is created
                List<Object> inner = new ArrayList<>(Arrays.asList(new Leaf("leaf"), new ArrayList<>(List.of("x"))));
                List<Object> outer = new ArrayList<>(List.of(inner));
                Cons chain = new Cons(new Reader(outer), null);
                for (int k = 0; k < depth; k++) {
                    chain = new Cons(k, chain);
                }
                Holder holder = new Holder();
                holder.value = chain;
                Object[] original = {outer, holder};

                Object[] clone = cloner.clone(original);

                Cons last = (Cons) ((Holder) clone[1]).value;
                while (last.tail() != null) {
                    last = last.tail();
                }
                assertThat(traversal + ", depth " + depth, ((Reader) last.head()).seen(), is("[[Leaf[name=leaf], [x]]]"));
            }
        }
    }

    /**
     * An object of a copier of the user.
     */
    static final class UserPair {

        Object first;

        Object second;

        static UserPair of(Object first, Object second) {
            UserPair pair = new UserPair();
            pair.first = first;
            pair.second = second;
            return pair;
        }

    }

    /**
     * The ways in which a copier of the user asks for the clones: the context gives them at once, beyond the depth too.
     */
    static Map<String, ObjectCopier<UserPair>> copiers() {
        Map<String, ObjectCopier<UserPair>> copiers = new LinkedHashMap<>();
        copiers.put("second phase, copy(value)", new TwoPhaseObjectCopier<>() {

            @Override
            public UserPair allocate(UserPair original) {
                return new UserPair();
            }

            @Override
            public void deepCopy(UserPair original, UserPair clone, CopyContext context) throws Exception {
                clone.first = context.copy(original.first);
                clone.second = context.copy(original.second);
            }

        });
        copiers.put("second phase, copy(value, setter)", new TwoPhaseObjectCopier<>() {

            @Override
            public UserPair allocate(UserPair original) {
                return new UserPair();
            }

            @Override
            public void deepCopy(UserPair original, UserPair clone, CopyContext context) throws Exception {
                context.copy(original.first, value -> clone.first = value);
                context.copy(original.second, value -> clone.second = value);
            }

        });
        copiers.put("task", (original, context) -> {
            UserPair clone = context.register(new UserPair());
            context.thenInvoke(() -> clone.first = context.copy(original.first));
            context.thenInvoke(() -> clone.second = context.copy(original.second));
            return clone;
        });
        copiers.put("single phase", (original, context) -> {
            UserPair clone = context.register(new UserPair());
            clone.first = context.copy(original.first);
            clone.second = context.copy(original.second);
            return clone;
        });
        copiers.put("complete values", (original, context) ->
            context.register(UserPair.of(context.copyComplete(original.first), context.copyComplete(original.second))));
        return copiers;
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void copierOfTheUserGetsARecordSharedWithTheGraphAtAnyDepth(CloningMode mode) {
        copiers().forEach((name, copier) -> {
            Cloner cloner = Cloners.builder().mode(mode).copier(UserPair.class, copier).build();
            for (int depth : new int[] {0, 62, 63, 64, 65, 66, 200}) {
                for (boolean before : new boolean[] {true, false}) {
                    for (boolean list : new boolean[] {true, false}) {
                        // the holder of both gives the record to the driver beyond the depth, before or after the
                        // copier of the user asks for it
                        Leaf shared = new Leaf(new String("leaf"));
                        UserPair pair = UserPair.of("x", shared);
                        Object first = before ? shared : pair;
                        Object second = before ? pair : shared;
                        Object chain = list ? new ArrayList<>(List.of(first, second)) : new Object[] {first, second};
                        for (int k = 0; k < depth; k++) {
                            chain = new Cons(chain, null);
                        }

                        Object clone = cloner.clone(chain);

                        while (clone instanceof Cons cons) {
                            clone = cons.head();
                        }
                        Object[] clones = clone instanceof List<?> elements ? elements.toArray() : (Object[]) clone;
                        String shape = name + ", depth " + depth + ", " + before + ", " + list;
                        assertThat(shape, ((UserPair) clones[before ? 1 : 0]).first, is("x"));
                        assertThat(shape, ((UserPair) clones[before ? 1 : 0]).second, sameInstance(clones[before ? 0 : 1]));
                        assertThat(shape, clones[before ? 0 : 1], is(shared));
                    }
                }
            }
        });
    }

    record Customer(String name) {
    }

    record Address(Customer owner, String city) {
    }

    record Group(List<Customer> members, int size) {

        Group(List<Customer> members) {
            this(members, 0);
        }

        Group {
            size = members.size();
        }

    }

    /**
     * An object copied by its fields with two records, the second one needs the first.
     */
    static final class Order {

        Customer customer;

        Object second;

    }

    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void recordWhichNeedsAnotherOneGivenToTheDriverIsNotACycle(CloningMode mode) {
        TraversalAlgorithm[] traversals = mode == CloningMode.SEQUENTIAL ? TraversalAlgorithm.values()
            : new TraversalAlgorithm[] {null};
        for (TraversalAlgorithm traversal : traversals) {
            ReflectionClonerBuilder builder = Cloners.builder().mode(mode);
            if (traversal != null) {
                builder.traversalAlgorithm(traversal);
            }
            Cloner cloner = builder.build();
            for (int depth : new int[] {10, 64, 65, 66, 200}) {
                for (boolean throughList : new boolean[] {false, true}) {
                    // the second phase of the order gives both records to the driver beyond the depth
                    Order order = new Order();
                    order.customer = new Customer("c");
                    order.second = throughList ? new Group(new ArrayList<>(List.of(order.customer)))
                        : new Address(order.customer, "city");
                    Cons chain = new Cons(order, null);
                    for (int k = 0; k < depth; k++) {
                        chain = new Cons(k, chain);
                    }
                    String name = traversal + ", depth " + depth + ", through a list: " + throughList;

                    Cons clone = cloner.clone(chain);

                    while (clone.tail() != null) {
                        clone = clone.tail();
                    }
                    Order orderClone = (Order) clone.head();
                    if (throughList) {
                        assertThat(name, ((Group) orderClone.second).size(), is(1));
                        assertThat(name, ((Group) orderClone.second).members().get(0), sameInstance(orderClone.customer));
                    }
                    else {
                        assertThat(name, ((Address) orderClone.second).owner(), sameInstance(orderClone.customer));
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void listOfARecordAndAnotherOneWhichNeedsItIsNotACycle(CloningMode mode) {
        record Pair(Leaf first, String note) {
        }
        for (int depth : new int[] {10, 64, 100}) {
            Leaf leaf = new Leaf("a");
            Cons chain = new Cons(new ArrayList<>(List.of(leaf, new Pair(leaf, "the same leaf"))), null);
            for (int k = 0; k < depth; k++) {
                chain = new Cons(k, chain);
            }

            Cons clone = Cloners.builder().mode(mode).build().clone(chain);

            while (clone.tail() != null) {
                clone = clone.tail();
            }
            List<?> list = (List<?>) clone.head();
            assertThat("depth " + depth, ((Pair) list.get(1)).first(), sameInstance(list.get(0)));
        }
    }


    /**
     * A link of a chain copied by its fields, which may also refer to an object further down.
     */
    static final class FieldsLink {

        Object shortcut;

        Object next;

    }

    /**
     * A link of a chain created from values: its constructor checks that the chain below it is complete.
     */
    record CheckedLink(Object shortcut, Object next) {

        CheckedLink {
            for (Object link = next; !(link instanceof String); ) {
                Object below = link instanceof CheckedLink checked ? checked.next() : ((FieldsLink) link).next;
                if (below == null) {
                    throw new IllegalStateException("The chain below the record is not complete");
                }
                link = below;
            }
        }

    }

    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "RECURSIVE"})
    void chainWithAShortcutBeyondTheDepthIsCompleteForTheRecords(CloningMode mode) {
        TraversalAlgorithm[] traversals = mode == CloningMode.SEQUENTIAL ? TraversalAlgorithm.values()
            : new TraversalAlgorithm[] {null};
        for (TraversalAlgorithm traversal : traversals) {
            ReflectionClonerBuilder builder = Cloners.builder().mode(mode);
            if (traversal != null) {
                builder.traversalAlgorithm(traversal);
            }
            // the object at 10 refers to the record at 1 too: the record is given to the driver by the second phase
            // of the object at 0 deep down, the records up the chain need it complete
            List<Object> links = new ArrayList<>();
            Object next = "leaf";
            for (int k = 0; k < 150; k++) {
                Object shortcut = k == 10 ? links.get(1) : "s";
                if (k % 2 == 0) {
                    FieldsLink link = new FieldsLink();
                    link.shortcut = shortcut;
                    link.next = next;
                    next = link;
                }
                else {
                    next = new CheckedLink(shortcut, next);
                }
                links.add(next);
            }
            Object[] original = {next};

            Object[] clone = builder.build().clone(original);

            assertThat(String.valueOf(traversal), clone[0], instanceOf(CheckedLink.class));
        }
    }


    /**
     * Copied by a single-phase copier of the user, which reads the depth of its value when it creates the clone.
     */
    static final class Snapshot {

        final Object value;

        final int seen;

        Snapshot(Object value) {
            this.value = value;
            this.seen = depthBelow(value);
        }

    }

    /**
     * Two values, copied by its fields in this order.
     */
    static final class Pair {

        Object first;

        Object second;

    }

    private static int depthBelow(Object value) {
        int depth = 0;
        for (Object next = value; next != null; depth++) {
            if (next instanceof Snapshot snapshot) {
                next = snapshot.value;
            }
            else if (next instanceof Holder holder) {
                next = holder.value;
            }
            else if (next instanceof Cons cons) {
                next = cons.head();
            }
            else {
                break;
            }
        }
        return depth;
    }

    private static ReflectionClonerBuilder withSnapshots(CloningMode mode) {
        return Cloners.builder().mode(mode).copier(Snapshot.class, (ObjectCopier<Snapshot>) (original, context) ->
            context.register(new Snapshot(context.copyComplete(original.value))));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void copierOfTheUserGetsItsValueCompleteBeyondTheDepth(CloningMode mode) {
        Object chain = "end";
        for (int k = 0; k < 300; k++) {
            // a copier of the user, then an object copied by its fields, then a record
            Holder holder = new Holder();
            holder.value = new Cons(chain, null);
            chain = new Snapshot(holder);
        }

        Object clone = withSnapshots(mode).build().clone(chain);

        assertThat(depthBelow(clone), is(depthBelow(chain)));
        // the records below a copier waited for the driver, which created them after the copier had returned
        for (Object next = clone; next instanceof Snapshot snapshot; next = ((Cons) ((Holder) snapshot.value).value).head()) {
            assertThat(snapshot.seen, is(depthBelow(snapshot.value)));
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void recordGivenToTheDriverBeforeACopierOfTheUserIsNotACycle(CloningMode mode) {
        Snapshot snapshot = new Snapshot(new Cons("x", null));
        Pair pair = new Pair();
        // given to the driver by the second phase of the pair, then the copier creates a record by a nested run
        pair.first = new Cons(snapshot, null);
        pair.second = snapshot;
        Object chain = pair;
        for (int k = 0; k < 70; k++) {
            chain = new Cons(chain, null);
        }

        // the nested run created the record given before, which needs the object of the copier: reported as a cycle
        Object clone = withSnapshots(mode).build().clone(chain);

        Object inner = clone;
        while (inner instanceof Cons cons) {
            inner = cons.head();
        }
        Pair pairClone = (Pair) inner;
        assertThat(((Cons) pairClone.first).head(), sameInstance(pairClone.second));
        Snapshot snapshotClone = (Snapshot) pairClone.second;
        assertThat(snapshotClone.seen, is(depthBelow(snapshotClone.value)));
    }

    /**
     * A list which copies itself: every level is a level of the stack.
     */
    static final class CopyableLink implements Copyable<CopyableLink> {

        CopyableLink next;

        @Override
        public CopyableLink copy(CopyContext context) {
            CopyableLink clone = context.register(new CopyableLink());
            try {
                clone.next = context.copy(next);
            }
            catch (ClonerException | StackOverflowError e) {
                throw e;
            }
            catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return clone;
        }

    }

    @ParameterizedTest
    @EnumSource(value = CloningMode.class, names = {"SEQUENTIAL", "PARALLEL"})
    void chainOfCopyableObjectsDeeperThanTheStackNamesTheLimitedObjects(CloningMode mode) {
        CopyableLink chain = null;
        for (int k = 0; k < DEPTH; k++) {
            CopyableLink link = new CopyableLink();
            link.next = chain;
            chain = link;
        }
        CopyableLink deep = chain;

        ClonerException e = Assertions.assertThrows(ClonerException.class,
            () -> Cloners.builder().mode(mode).build().clone(deep));

        assertThat(e.getCause(), instanceOf(StackOverflowError.class));
        assertThat(e.getMessage(), containsString("Copyable objects and of objects of single-phase custom copiers"));
        assertThat(e.getMessage(), containsString("TwoPhaseObjectCopier"));
        assertThat(e.getMessage(), not(containsString("records")));
    }

}
