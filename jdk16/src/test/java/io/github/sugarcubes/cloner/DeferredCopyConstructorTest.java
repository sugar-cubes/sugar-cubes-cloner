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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.github.sugarcubes.cloner.generation.CopyConstructors;

/**
 * Copy constructors nested deeper than the context allows are created later; a record needs its components complete
 * at once.
 */
class DeferredCopyConstructorTest {

    record Holder(Link link) {
    }

    /**
     * A chain longer than the depth of nested copy constructors, every even link also holds the next one in a record.
     */
    static final class Link {

        final int value;

        Link next;

        Holder holder;

        Link(int value) {
            this.value = value;
        }

        private Link(CopyConstructors marker, Link original, CopyContext context) throws Exception {
            super();
            CopyConstructors.register(context, this);
            this.value = original.value;
            this.next = (Link) CopyConstructors.copy(context, original.next, this, Link.class, "next");
            this.holder = (Holder) CopyConstructors.copy(context, original.holder, this, Link.class, "holder");
        }

        static Link chain(int length) {
            Link head = null;
            for (int k = length - 1; k >= 0; k--) {
                Link link = new Link(k);
                link.next = head;
                link.holder = head != null && k % 2 == 0 ? new Holder(head) : null;
                head = link;
            }
            return head;
        }

    }

    @Test
    void executorOfOneThreadCreatesTheDeferredObjects() {
        Link original = Link.chain(200);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Cloner cloner = Cloners.builder().executor(executor).build();

            // the copy of the array runs the copy of the chain in the worker
            Object[] clones = Assertions.assertTimeoutPreemptively(Duration.ofSeconds(20),
                () -> cloner.clone(new Object[] {original}));
            Link clone = (Link) clones[0];

            int count = 0;
            for (Link link = clone; link != null; link = link.next) {
                Assertions.assertEquals(count, link.value);
                if (link.holder != null) {
                    Assertions.assertSame(link.next, link.holder.link());
                }
                count++;
            }
            Assertions.assertEquals(200, count);
        }
        finally {
            executor.shutdownNow();
        }
    }

    /**
     * Places where the copying threads stop until the test lets them go on.
     */
    static final class Gates {

        private final Map<String, CountDownLatch> opened = new ConcurrentHashMap<>();

        private final Map<String, CountDownLatch> reached = new ConcurrentHashMap<>();

        private static CountDownLatch latch(Map<String, CountDownLatch> latches, String name) {
            return latches.computeIfAbsent(name, key -> new CountDownLatch(1));
        }

        void pass(String name) throws InterruptedException {
            latch(reached, name).countDown();
            Assertions.assertTrue(latch(opened, name).await(20, TimeUnit.SECONDS), name);
        }

        void open(String name) {
            latch(opened, name).countDown();
        }

        void awaitReached(String name) throws InterruptedException {
            Assertions.assertTrue(latch(reached, name).await(20, TimeUnit.SECONDS), name);
        }

    }

    /**
     * An object whose copier stops at the gate of its name.
     */
    static final class Gate {

        final String name;

        Gate(String name) {
            this.name = name;
        }

    }

    /**
     * Stops at its gate, then copies the target: created from complete values.
     */
    static final class Waiter implements Copyable<Waiter> {

        final transient Gates gates;

        Object target;

        Waiter(Gates gates) {
            this.gates = gates;
        }

        @Override
        public Waiter copy(CopyContext context) {
            try {
                gates.pass("waiter");
                Waiter clone = new Waiter(gates);
                clone.target = context.copy(target);
                return context.register(clone);
            }
            catch (RuntimeException e) {
                throw e;
            }
            catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

    }

    record Box(Object value) {
    }

    static final class Triple {

        Object first;

        Triple next;

        Object last;

        Triple() {
        }

        private Triple(CopyConstructors marker, Triple original, CopyContext context) throws Exception {
            super();
            CopyConstructors.register(context, this);
            this.first = CopyConstructors.copy(context, original.first, this, Triple.class, "first");
            this.next = (Triple) CopyConstructors.copy(context, original.next, this, Triple.class, "next");
            this.last = CopyConstructors.copy(context, original.last, this, Triple.class, "last");
        }

    }

    /**
     * The graph has no cycle. The threads are held at the gates to get the order of the events: thread 2 waits for
     * the triple {@code x} for the record, finds that nobody has started the deferred triple behind it and creates it
     * itself, with the gate "slow" in it; thread 1 then asks for the clone of "slow". Thread 2 does not wait while
     * it creates the objects: thread 1 waits for it.
     */
    @Test
    void threadWhichCreatesTheDeferredObjectIsNotListedAsWaiting() throws Exception {
        Gates gates = new Gates();
        Gate slow = new Gate("slow");
        Waiter waiter = new Waiter(gates);
        waiter.target = slow;
        Triple deferred = new Triple();
        deferred.first = slow;
        Triple x = new Triple();
        x.first = new Gate("gate1");
        x.next = deferred;
        x.last = waiter;
        Triple head = x;
        // x is the last triple created at once, the one behind it is deferred
        for (int k = 0; k < 63; k++) {
            Triple triple = new Triple();
            triple.next = head;
            head = triple;
        }
        Object[] original = {
            new ArrayList<>(List.of(waiter)),
            new ArrayList<>(List.of(head, new Gate("gate3"))),
            new ArrayList<>(List.of(new Gate("gate2"), new Box(x))),
        };
        ExecutorService executor = Executors.newFixedThreadPool(3);
        ExecutorService caller = Executors.newSingleThreadExecutor();
        try {
            Cloner cloner = Cloners.builder().executor(executor)
                .copier(Gate.class, (ObjectCopier<Gate>) (gate, context) -> {
                    gates.pass(gate.name);
                    return context.register(new Gate(gate.name));
                })
                .build();

            Future<Object[]> clone = caller.submit(() -> cloner.clone(original));
            // thread 1 creates the waiter, it has no clone yet
            gates.awaitReached("waiter");
            // thread 3 constructs x
            gates.awaitReached("gate1");
            // thread 2 creates the record of x: it waits for x to be complete
            gates.open("gate2");
            Thread.sleep(500);
            // x is constructed, the deferred triple and the waiter are its holes
            gates.open("gate1");
            // thread 3 is busy: the pool does not run the task of the deferred triple
            gates.awaitReached("gate3");
            // thread 2 creates the deferred triple itself, inside its wait for x, and "slow" for it
            gates.awaitReached("slow");
            // thread 1 copies "slow", which thread 2 is creating
            gates.open("waiter");
            Thread.sleep(1000);
            gates.open("slow");
            gates.open("gate3");

            Object[] clones = clone.get(20, TimeUnit.SECONDS);
            Waiter waiterClone = (Waiter) ((List<?>) clones[0]).get(0);
            Box boxClone = (Box) ((List<?>) clones[2]).get(1);
            Triple xClone = (Triple) boxClone.value();
            Assertions.assertSame(waiterClone, xClone.last);
            Assertions.assertSame(waiterClone.target, xClone.next.first);
        }
        finally {
            for (String name : new String[] {"waiter", "gate1", "gate2", "gate3", "slow"}) {
                gates.open(name);
            }
            executor.shutdownNow();
            caller.shutdownNow();
        }
    }

}
