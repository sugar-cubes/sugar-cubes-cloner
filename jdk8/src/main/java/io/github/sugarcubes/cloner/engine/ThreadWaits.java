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

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

/**
 * The slots which the threads of the parallel mode wait for, see {@link ParallelCopyContext#await}: what the threads
 * need of each other is found through them, see {@link SlotDependencies}.
 *
 * @author Maxim Butov
 */
final class ThreadWaits {

    /**
     * Maximal time of a single wait, after which the waiting thread checks for a reference cycle again.
     */
    private static final long CYCLE_CHECK_INTERVAL_MILLIS = 100;

    /**
     * Slots which threads are waiting for.
     */
    private final Map<Thread, CloneSlot> waits = new ConcurrentHashMap<>();

    /**
     * Number of the times the waiting threads were woken: a thread which has checked everything before the last one does
     * not start to wait, see {@link #wakeAll()}.
     */
    private final AtomicInteger wakeUps = new AtomicInteger();

    /**
     * Number of the waits started, see {@link #start(CloneSlot)}.
     */
    private final AtomicInteger starts = new AtomicInteger();

    /**
     * The current thread waits for the slot.
     *
     * <p>Of the threads which wait for each other, the one which increments the counter last sees all that the others
     * have written before they incremented it: which slots they are busy with, see {@link ConcurrentCloneSlot}, and what
     * they wait for. So at least one of them finds the reference cycle.</p>
     *
     * @param slot slot
     */
    void start(CloneSlot slot) {
        waits.put(Thread.currentThread(), slot);
        starts.incrementAndGet();
    }

    /**
     * The current thread does not wait.
     */
    void finish() {
        waits.remove(Thread.currentThread());
    }

    /**
     * Returns the number of the wake-ups, read before the checks which the wait depends on.
     *
     * @return number
     */
    int wakeUps() {
        return wakeUps.get();
    }

    /**
     * Waits for a change of the slot or of what it depends on.
     *
     * @param slot slot
     * @param ready readiness of the slot
     * @param seen {@link #wakeUps()} before the checks of the caller: it does not wait if there was one after them
     * @throws InterruptedException if the current thread is interrupted
     */
    void awaitChange(CloneSlot slot, Predicate<CloneSlot> ready, int seen) throws InterruptedException {
        slot.awaitChange(it -> ready.test(it) || wakeUps.get() != seen, CYCLE_CHECK_INTERVAL_MILLIS);
    }

    /**
     * Wakes the waiting threads: what they wait for has not changed, but what it depends on has.
     */
    void wakeAll() {
        wakeUps.incrementAndGet();
        for (CloneSlot slot : waits.values()) {
            slot.wake();
        }
    }

    /**
     * Wakes the thread which has the object the slot waits for among those it has not started, if it waits itself: it
     * creates the object or gives it back, see {@link #idleOfAny(ValuesDriver)}.
     *
     * @param slot slot
     */
    void wakeForIdle(CloneSlot slot) {
        if (SlotDependencies.findBlocker(slot, CloneSlot::isIdle, waits) != null) {
            wakeAll();
        }
    }

    /**
     * Finds an object which the slot depends on, directly or through other threads, and which the driver of the current
     * thread has, but has not started, see {@link CloneSlot#isIdle()}. Nobody else can create it, and a thread which
     * waits for it does not take the wait for a reference cycle, so the current thread must create it or give it back
     * before it waits.
     *
     * @param slot slot which a thread waits for
     * @param driver driver of the current thread
     * @return slot or {@code null}
     */
    CloneSlot idleOf(CloneSlot slot, ValuesDriver driver) {
        return SlotDependencies.findBlocker(slot,
            it -> it.isIdle() && it.isBusyByCurrentThread() && driver.isGiven(it), waits);
    }

    /**
     * Finds an object as {@link #idleOf(CloneSlot, ValuesDriver)} does which any thread waits for.
     *
     * @param driver driver of the current thread
     * @return slot or {@code null}
     */
    CloneSlot idleOfAny(ValuesDriver driver) {
        for (CloneSlot awaited : waits.values()) {
            CloneSlot found = idleOf(awaited, driver);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    /**
     * Tells whether the current thread would never get the slot: it waits for this thread, or for postponed objects
     * which wait for each other.
     *
     * @param slot slot
     * @return {@code true} if it is a reference cycle
     */
    boolean isCycle(CloneSlot slot) {
        return SlotDependencies.dependsOn(slot, Thread.currentThread(), waits) || SlotDependencies.isDeadlock(slot);
    }

}
