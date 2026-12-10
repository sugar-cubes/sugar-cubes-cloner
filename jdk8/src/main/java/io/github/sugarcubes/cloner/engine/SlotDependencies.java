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
     * {@link AbstractCopyContext#copyNow(Object)}.
     *
     * @param start slot
     * @return slot which nobody has started or {@code null}
     */
    static CloneSlot unstartedBlocker(CloneSlot start) {
        return find(start, CloneSlot::isUnstarted, slot -> null);
    }

    /**
     * Tells whether the slot waits, directly or transitively, for the given thread: through the thread busy with a
     * slot, the holes of a slot and the slot a thread waits for.
     *
     * @param start slot
     * @param thread thread
     * @param waits slots which the threads wait for
     * @return {@code true} if waiting for the slot would wait for the thread
     */
    static boolean dependsOn(CloneSlot start, Thread thread, Map<Thread, CloneSlot> waits) {
        return find(start, slot -> slot.getBusyThread() == thread, slot -> {
            Thread busy = slot.getBusyThread();
            return busy != null ? waits.get(busy) : null;
        }) != null;
    }

    /**
     * Walks the slots which the start slot waits for.
     *
     * @param start slot
     * @param target the slot looked for
     * @param awaitedBy the slot which the thread busy with a slot waits for, or {@code null}
     * @return the first target found or {@code null}
     */
    private static CloneSlot find(CloneSlot start, Predicate<CloneSlot> target,
        Function<CloneSlot, CloneSlot> awaitedBy) {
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
                pending.push(awaited);
            }
            for (CloneSlot blocker : slot.getBlockers()) {
                pending.push(blocker);
            }
        }
        return null;
    }

}
