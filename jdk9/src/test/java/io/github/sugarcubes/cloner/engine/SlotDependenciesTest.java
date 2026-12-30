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
package io.github.sugarcubes.cloner.engine;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * The search for reference cycles of the parallel mode reads the state of the other threads while they go on.
 */
class SlotDependenciesTest {

    /**
     * Waits until the thread waits.
     */
    private static void awaitWaiting(Thread thread) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (thread.getState() != Thread.State.TIMED_WAITING && thread.getState() != Thread.State.WAITING) {
            Assertions.assertTrue(System.nanoTime() < deadline, "the thread does not wait");
            Thread.sleep(1);
        }
    }

    @Test
    void aCycleIsFoundThroughTheThreadBusyWithASlot() throws Exception {
        CloneSlot mine = new ConcurrentCloneSlot(new Object());
        CloneSlot other = new ConcurrentCloneSlot(new Object());
        Assertions.assertTrue(mine.start());
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<Thread> busy = executor.submit(() -> {
                other.start();
                started.countDown();
                done.await();
                return Thread.currentThread();
            });
            Assertions.assertTrue(started.await(10, TimeUnit.SECONDS));
            // the other thread is busy with its slot and waits for the slot of this thread
            Map<Thread, CloneSlot> waits = new HashMap<>();
            waits.put(other.getBusyThread(), mine);

            Assertions.assertTrue(SlotDependencies.dependsOn(other, Thread.currentThread(), waits));

            done.countDown();
            busy.get(10, TimeUnit.SECONDS);
        }
        finally {
            executor.shutdownNow();
        }
    }

    @Test
    void aPathReadAtDifferentMomentsIsNoCycle() throws Exception {
        CloneSlot mine = new ConcurrentCloneSlot(new Object());
        CloneSlot other = new ConcurrentCloneSlot(new Object());
        Assertions.assertTrue(mine.start());
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        CountDownLatch finished = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            executor.submit(() -> {
                other.start();
                started.countDown();
                finish.await();
                other.register(new Object());
                other.release(true);
                finished.countDown();
                return null;
            });
            Assertions.assertTrue(started.await(10, TimeUnit.SECONDS));
            Thread busy = other.getBusyThread();
            // the walk has read the thread busy with the other slot; before it reads what the thread waits for, the
            // thread finishes the slot and waits for the slot of this thread
            Map<Thread, CloneSlot> waits = new HashMap<Thread, CloneSlot>() {
                @Override
                public CloneSlot get(Object thread) {
                    if (thread == busy && finish.getCount() != 0) {
                        finish.countDown();
                        try {
                            Assertions.assertTrue(finished.await(10, TimeUnit.SECONDS));
                        }
                        catch (InterruptedException e) {
                            throw new IllegalStateException(e);
                        }
                    }
                    return thread == busy ? mine : null;
                }
            };

            Assertions.assertFalse(SlotDependencies.dependsOn(other, Thread.currentThread(), waits));
        }
        finally {
            executor.shutdownNow();
        }
    }

    @Test
    void aSlotReadyWhenTheCycleIsFoundIsReady() throws Exception {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        ParallelCopyContext context = new ParallelCopyContext(null, Collections.emptyMap(), executor);
        CloneSlot mine = new ConcurrentCloneSlot(new Object());
        CloneSlot other = new ConcurrentCloneSlot(new Object());
        Assertions.assertTrue(mine.start());
        Thread[] busy = new Thread[1];
        CountDownLatch started = new CountDownLatch(1);
        try {
            // the other thread has created its object and runs its second phase, which waits for the object of this
            // thread
            Future<Boolean> waiting = executor.submit(() -> {
                busy[0] = Thread.currentThread();
                other.start();
                other.created(new Object(), null);
                other.claimSecondPhase();
                started.countDown();
                return context.await(mine, mine.original, CloneSlot::isCreated);
            });
            Assertions.assertTrue(started.await(10, TimeUnit.SECONDS));
            awaitWaiting(busy[0]);
            // this thread needs the other object created: it was not when the thread looked, it is when the thread
            // finds the cycle through the second phase
            AtomicInteger asked = new AtomicInteger();
            Predicate<CloneSlot> created = slot -> asked.getAndIncrement() > 0;

            Assertions.assertTrue(context.await(other, other.original, created));

            mine.register(new Object());
            waiting.get(10, TimeUnit.SECONDS);
        }
        finally {
            executor.shutdownNow();
        }
    }

    @Test
    void postponedObjectsWhichWaitForEachOtherAreADeadlock() {
        CloneSlot first = new ConcurrentCloneSlot(new Object());
        CloneSlot second = new ConcurrentCloneSlot(new Object());
        CloneSlot third = new ConcurrentCloneSlot(new Object());
        Assertions.assertTrue(first.start());
        Assertions.assertTrue(second.start());
        Assertions.assertTrue(third.start());

        first.postpone(second);
        second.postpone(third);
        Assertions.assertFalse(first.start());
        Assertions.assertFalse(SlotDependencies.isDeadlock(first), "the third one is being created");

        third.postpone(first);
        Assertions.assertTrue(SlotDependencies.isDeadlock(first));
        Assertions.assertTrue(SlotDependencies.isDeadlock(third));
    }

    @Test
    void aPostponedObjectIsCreatedAfterTheOneItWaitsFor() {
        CloneSlot blocker = new ConcurrentCloneSlot(new Object());
        CloneSlot waiting = new ConcurrentCloneSlot(new Object());
        Assertions.assertTrue(blocker.start());
        Assertions.assertTrue(waiting.start());
        waiting.postpone(blocker);
        Assertions.assertTrue(blocker.awaitedBy(waiting));
        Assertions.assertNull(SlotDependencies.unstartedBlocker(waiting));

        blocker.register(new Object());
        blocker.completed();
        Assertions.assertTrue(blocker.isAwaited());
        Assertions.assertEquals(Collections.singletonList(waiting), blocker.takePostponed());
        Assertions.assertFalse(blocker.isAwaited());
        Assertions.assertFalse(SlotDependencies.isDeadlock(waiting), "its blocker exists already");
        waiting.holeFilled(blocker);

        Assertions.assertSame(waiting, SlotDependencies.unstartedBlocker(waiting));
        Assertions.assertTrue(waiting.start());
        Assertions.assertFalse(blocker.awaitedBy(waiting), "the clone exists");
    }

}
