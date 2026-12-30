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

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * What a slot waits for: the slots of its holes and, in the parallel mode, the thread busy with a slot and what that
 * thread waits for. Walked when a thread has to wait, never on the hot path.
 *
 * @author Maxim Butov
 */
final class SlotDependencies {

    private SlotDependencies() {
    }

    /**
     * Finds an object which the slot waits for, directly or transitively through its holes, and which nobody has
     * started to copy: a copy constructor nested too deep is created by a task, see
     * {@link AbstractCopyContext#copyNow(Object)}; a postponed object whose blocker exists by now is created again.
     *
     * @param start slot
     * @return slot which nobody has started or {@code null}
     */
    static CloneSlot unstartedBlocker(CloneSlot start) {
        return find(start, slot -> slot.isUnstarted() && !slot.isPostponed(), slot -> null, null);
    }

    /**
     * Tells whether the slot waits, directly or transitively, for the given thread: through the thread busy with a
     * slot, the holes of a slot and the slot a thread waits for.
     *
     * <p>The other threads go on while the walk reads their state: a thread read busy with a slot may finish it and
     * wait for the given thread before the walk reads what it waits for, a path which never existed at once. The path
     * found is read again and counts only if it still holds: a real cycle does not change, all its threads wait.</p>
     *
     * @param start slot
     * @param thread thread
     * @param waits slots which the threads wait for
     * @return {@code true} if waiting for the slot would wait for the thread
     */
    static boolean dependsOn(CloneSlot start, Thread thread, Map<Thread, CloneSlot> waits) {
        IdentityHashMap<CloneSlot, CloneSlot> reachedFrom = new IdentityHashMap<>();
        CloneSlot found = find(start, slot -> slot.getBusyThread() == thread, slot -> awaitedBy(slot, waits),
            reachedFrom);
        if (found == null) {
            return false;
        }
        for (CloneSlot slot = found; slot != start; ) {
            CloneSlot from = reachedFrom.get(slot);
            if (awaitedBy(from, waits) != slot && !Arrays.asList(from.getBlockers()).contains(slot)) {
                return false;
            }
            slot = from;
        }
        return found.getBusyThread() == thread;
    }

    /**
     * Finds an object which the slot waits for, directly or transitively, as {@link #dependsOn} does.
     *
     * @param start slot
     * @param target the slot looked for
     * @param waits slots which the threads wait for
     * @return slot or {@code null}
     */
    static CloneSlot findBlocker(CloneSlot start, Predicate<CloneSlot> target, Map<Thread, CloneSlot> waits) {
        return find(start, target, slot -> awaitedBy(slot, waits), null);
    }

    /**
     * Tells whether the slot waits, directly or transitively, only for postponed objects which wait for each other, see
     * {@link CloneSlot#postpone(CloneSlot)}: nobody will create any of them.
     *
     * <p>The other threads go on while the walk reads the slots, but what it finds does not change: an object stays
     * postponed until the object it waits for is created, and that one is read later, not created.</p>
     *
     * @param start slot
     * @return {@code true} if the slot will never be ready
     */
    static boolean isDeadlock(CloneSlot start) {
        return find(start, slot -> slot.isBusy() || slot.isClaimable() || slot.isFailed()
            || (slot != start && slot.isCreated()) || slot.getBlockers().length == 0, slot -> null, null) == null;
    }

    /**
     * Returns the slot which the thread busy with the slot waits for, or {@code null}, also if the thread does not wait
     * for the sake of the slot: it creates the object when it finds that others wait for it, see
     * {@link CloneSlot#isIdle()}.
     */
    private static CloneSlot awaitedBy(CloneSlot slot, Map<Thread, CloneSlot> waits) {
        Thread busy = slot.isIdle() ? null : slot.getBusyThread();
        return busy != null ? waits.get(busy) : null;
    }

    /**
     * Walks the slots which the start slot waits for.
     *
     * @param start slot
     * @param target the slot looked for
     * @param awaitedBy the slot which the thread busy with a slot waits for, or {@code null}
     * @param reachedFrom if not {@code null}, gets the slot from which each slot was reached first
     * @return the first target found or {@code null}
     */
    private static CloneSlot find(CloneSlot start, Predicate<CloneSlot> target,
        Function<CloneSlot, CloneSlot> awaitedBy, IdentityHashMap<CloneSlot, CloneSlot> reachedFrom) {
        Set<CloneSlot> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<CloneSlot> pending = new ArrayDeque<>();
        pending.push(start);
        while (!pending.isEmpty()) {
            CloneSlot slot = pending.pop();
            if (!visited.add(slot)) {
                continue;
            }
            if (target.test(slot)) {
                return slot;
            }
            CloneSlot awaited = awaitedBy.apply(slot);
            if (awaited != null) {
                push(pending, awaited, slot, reachedFrom);
            }
            for (CloneSlot blocker : slot.getBlockers()) {
                push(pending, blocker, slot, reachedFrom);
            }
        }
        return null;
    }

    private static void push(Deque<CloneSlot> pending, CloneSlot slot, CloneSlot from,
        IdentityHashMap<CloneSlot, CloneSlot> reachedFrom) {
        pending.push(slot);
        if (reachedFrom != null) {
            reachedFrom.putIfAbsent(slot, from);
        }
    }

}
