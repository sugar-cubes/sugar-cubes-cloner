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

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ParallelReflectionClonerTest extends AbstractClonerTests {

    static final class Node {

        Node left;

        Node right;

        static Node tree(int depth) {
            Node node = new Node();
            if (depth > 0) {
                node.left = tree(depth - 1);
                node.right = tree(depth - 1);
            }
            return node;
        }

    }

    public ParallelReflectionClonerTest() {
        super(Cloners.builder().mode(CloningMode.PARALLEL).build());
    }

    @Test
    void interruptedCloneFails() {
        ExecutorService executor = Executors.newFixedThreadPool(4);
        try {
            Cloner cloner = Cloners.builder().executor(executor).build();
            Node original = Node.tree(12);
            Thread.currentThread().interrupt();

            ClonerException exception = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(original));

            Assertions.assertTrue(Thread.currentThread().isInterrupted());
            Assertions.assertInstanceOf(InterruptedException.class, exception.getCause());
        }
        finally {
            Thread.interrupted();
            executor.shutdown();
        }
    }

    private static int depth(Node node) {
        return node == null ? 0 : 1 + Math.max(depth(node.left), depth(node.right));
    }

    @Test
    void cloneInTheOnlyThreadOfItsPoolReturns() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(1);
        try {
            Cloner cloner = Cloners.builder().executor(executor).build();
            Node original = Node.tree(12);

            // the thread which clones does the work no thread of the pool takes
            Node clone = executor.submit(() -> cloner.clone(original)).get(20, TimeUnit.SECONDS);

            Assertions.assertNotSame(original, clone);
            Assertions.assertEquals(depth(original), depth(clone));
        }
        finally {
            executor.shutdownNow();
        }
    }

    @Test
    void helpersRejectedByTheExecutorLeaveTheWorkToTheCallingThread() throws Exception {
        // no queue: every helper is rejected while the only thread clones
        ThreadPoolExecutor executor = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new SynchronousQueue<>(),
            new ThreadPoolExecutor.AbortPolicy());
        try {
            Cloner cloner = Cloners.builder().executor(executor).build();
            Node original = Node.tree(12);

            Node clone = executor.submit(() -> cloner.clone(original)).get(20, TimeUnit.SECONDS);

            Assertions.assertEquals(depth(original), depth(clone));
        }
        finally {
            executor.shutdownNow();
        }
    }

    @Test
    void helperWaitingInTheQueueDoesNotKeepTheCopy() throws Exception {
        ThreadPoolExecutor executor = (ThreadPoolExecutor) Executors.newFixedThreadPool(1);
        try {
            Cloner cloner = Cloners.builder().executor(executor).build();
            Node original = Node.tree(12);

            // the helpers of the copy wait in the queue while the only thread of the pool clones
            WeakReference<Node> clone = executor.submit(() -> {
                WeakReference<Node> reference = new WeakReference<>(cloner.clone(original));
                Assertions.assertFalse(executor.getQueue().isEmpty());
                for (int k = 0; k < 50 && reference.get() != null; k++) {
                    System.gc();
                    Thread.sleep(10);
                }
                return reference;
            }).get(60, TimeUnit.SECONDS);

            Assertions.assertNull(clone.get());
        }
        finally {
            executor.shutdownNow();
        }
    }

    /**
     * Runs a task in the thread which submits it, as a pool with {@code CallerRunsPolicy} does when it is full.
     */
    static final class DirectExecutor extends AbstractExecutorService {

        @Override
        public void execute(Runnable command) {
            command.run();
        }

        @Override
        public void shutdown() {
        }

        @Override
        public List<Runnable> shutdownNow() {
            return Collections.emptyList();
        }

        @Override
        public boolean isShutdown() {
            return false;
        }

        @Override
        public boolean isTerminated() {
            return false;
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) {
            return true;
        }

    }

    @Test
    void executorWhichRunsTasksInTheSubmittingThreadClones() throws Exception {
        ExecutorService caller = Executors.newSingleThreadExecutor();
        try {
            Cloner cloner = Cloners.builder().executor(new DirectExecutor()).build();
            Node original = Node.tree(12);

            // a helper run in the thread which works for the copy leaves at once
            Node clone = caller.submit(() -> cloner.clone(original)).get(20, TimeUnit.SECONDS);

            Assertions.assertNotSame(original, clone);
            Assertions.assertEquals(depth(original), depth(clone));
        }
        finally {
            caller.shutdownNow();
        }
    }

    /**
     * A root which copies itself, so the calling thread copies its values and may wait for a thread of the pool.
     */
    static final class Root implements Copyable<Root> {

        List<Object> list;

        /**
         * Copied after the list: the calling thread has two pieces of work then and gives the older one, the list,
         * to the pool.
         */
        Object next;

        Object view;

        /**
         * Run between the copies of the two fields.
         */
        Runnable pause = () -> { };

        @Override
        public Root copy(CopyContext context) {
            Root clone = context.register(new Root());
            try {
                clone.list = context.copy(list);
                clone.next = context.copy(next);
                pause.run();
                clone.view = context.copy(view);
            }
            catch (RuntimeException e) {
                throw e;
            }
            catch (Exception e) {
                // a checked exception of the context, as an interrupt, wrapped by the code of the user
                throw new IllegalStateException(e);
            }
            return clone;
        }

    }

    private static Root rootWith(Object last) {
        Root root = new Root();
        root.list = new ArrayList<>();
        for (int k = 0; k < 2000; k++) {
            root.list.add(new Node());
        }
        root.list.add(last);
        root.next = new Object[1];
        // created from complete values: the calling thread waits for the list, which the pool is filling
        root.view = List.of(root.list);
        return root;
    }

    @Test
    void failureOfAnotherThreadIsThrownAsItIsWhenTheCallingThreadWaits() {
        ExecutorService executor = Executors.newFixedThreadPool(4);
        try {
            Cloner cloner = Cloners.builder().executor(executor).build();
            Root original = rootWith(new Thread());

            // the calling thread met the failure of the pool in a part of the runs
            for (int k = 0; k < 50; k++) {
                Assertions.assertThrows(UncopyableObjectException.class, () -> cloner.clone(original));
            }
        }
        finally {
            executor.shutdown();
        }
    }

    /**
     * An object whose copier holds the thread of the pool which fills the list.
     */
    static final class Slow {
    }

    /**
     * An object of the rest of the graph, behind the arrays of the list.
     */
    static final class Rest {
    }

    @Test
    void interruptMetByTheCallingThreadInItsOwnCopyKeepsTheFlag() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(4);
        AtomicBoolean fillingStarted = new AtomicBoolean();
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger copiedRest = new AtomicInteger();
        try {
            Cloner cloner = Cloners.builder().executor(executor)
                .copier(Slow.class, (original, context) -> {
                    fillingStarted.set(true);
                    release.await();
                    return new Slow();
                })
                .copier(Rest.class, (original, context) -> {
                    copiedRest.incrementAndGet();
                    return new Rest();
                })
                .build();
            Root original = new Root();
            original.list = new ArrayList<>(List.of(new Slow(), new Object[] {new Rest()}, new Object[] {new Rest()}));
            original.next = new Object[1];
            original.view = List.of(original.list);
            // the calling thread comes to the view when a thread of the pool is filling the list: it has to wait
            original.pause = () -> {
                while (!fillingStarted.get()) {
                    Thread.onSpinWait();
                }
            };
            Thread.currentThread().interrupt();

            ClonerException exception = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(original));

            Assertions.assertTrue(Thread.interrupted());
            Assertions.assertTrue(exception.getMessage().contains("Interrupted"), exception.getMessage());
            // the thread of the pool ends its task, the rest is not copied in the background after clone() has thrown
            release.countDown();
            executor.shutdown();
            Assertions.assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
            Assertions.assertEquals(0, copiedRest.get());
        }
        finally {
            Thread.interrupted();
            release.countDown();
            executor.shutdown();
        }
    }


    /**
     * An object whose copier is still running when another one fails.
     */
    static final class Busy {
    }

    /**
     * An object whose copier fails.
     */
    static final class Broken {
    }

    @Test
    void failureWaitsForTheRunningTasks() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(4);
        CountDownLatch busyStarted = new CountDownLatch(1);
        AtomicBoolean busyFinished = new AtomicBoolean();
        AtomicInteger copiedRest = new AtomicInteger();
        try {
            Cloner cloner = Cloners.builder().executor(executor)
                .copier(Busy.class, (original, context) -> {
                    busyStarted.countDown();
                    Thread.sleep(500);
                    busyFinished.set(true);
                    return context.register(new Busy());
                })
                .copier(Broken.class, (original, context) -> {
                    Assertions.assertTrue(busyStarted.await(10, TimeUnit.SECONDS));
                    throw new IllegalStateException("broken");
                })
                .copier(Rest.class, (original, context) -> {
                    copiedRest.incrementAndGet();
                    return new Rest();
                })
                .build();
            // the inner arrays are filled by the tasks of the pool; clone() learns of the failure first
            Object[] original = {new Object[] {new Broken()}, new Object[] {new Busy()}};

            ClonerException exception = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(original));

            Assertions.assertEquals("broken", exception.getCause().getMessage());
            // clone() has waited for the copier which was running, nothing is copied after it has thrown
            Assertions.assertTrue(busyFinished.get());
            executor.shutdown();
            Assertions.assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        }
        finally {
            executor.shutdown();
        }
    }


    /**
     * A leaf of a tree, counted when copied.
     */
    static final class Leaf {
    }

    /**
     * A node with a value.
     */
    static final class Branch {

        Object value;

        Branch left;

        Branch right;

    }

    private static Branch branches(int depth) {
        Branch branch = new Branch();
        branch.value = new Leaf();
        if (depth > 0) {
            branch.left = branches(depth - 1);
            branch.right = branches(depth - 1);
        }
        return branch;
    }

    @Test
    void failureInAThreadOfTheExecutorStopsTheCopy() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(3);
        AtomicBoolean failed = new AtomicBoolean();
        AtomicInteger afterFailure = new AtomicInteger();
        AtomicReference<Thread> failedIn = new AtomicReference<>();
        try {
            Cloner cloner = Cloners.builder().executor(executor)
                .copier(Leaf.class, (original, context) -> {
                    if (failed.get()) {
                        afterFailure.incrementAndGet();
                    }
                    return context.register(new Leaf());
                })
                .copier(Broken.class, (original, context) -> {
                    failedIn.set(Thread.currentThread());
                    failed.set(true);
                    throw new IllegalStateException("broken");
                })
                .build();
            for (int round = 0; round < 5; round++) {
                // the broken object is in the oldest work of the thread which clones, given to the executor first
                Branch[] parts = new Branch[8];
                for (int k = 0; k < parts.length; k++) {
                    parts[k] = branches(12);
                }
                Branch last = parts[0];
                while (last.right != null) {
                    last = last.right;
                }
                last.value = new Broken();
                failed.set(false);
                afterFailure.set(0);

                ClonerException exception = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(parts));

                Assertions.assertEquals("broken", exception.getCause().getMessage());
                if (failedIn.get() != Thread.currentThread()) {
                    // tens of thousands were copied after the failure
                    Assertions.assertTrue(afterFailure.get() < 2000, "copied after the failure: " + afterFailure.get());
                }
            }
        }
        finally {
            executor.shutdown();
        }
    }

}
