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

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * The values which the walks of {@link AbstractCopyContext#completeDeeply(CloneSlot)} of a single thread left not
 * deeply complete, see {@link AbstractSingleThreadCopyContext}. In a single thread such a walk has completed every
 * object it could: what is left incomplete waits for objects which the thread is creating or completing up its stack,
 * or which its driver creates, see {@link ValuesDriver}. A later walk which meets the value does not walk it again,
 * only the objects up the stack whose references the walk did not follow and which are done since: the work they have
 * queued meanwhile is reachable through them. E.g. the children of a node, each with a record of the node, are all in
 * reference cycles through the records, and every record would walk all the children again.
 *
 * <p>Work queued by the second phase of an object is reachable through that object, which is up the stack. Work
 * queued otherwise, e.g. by a copier which creates its clone at once, could be reachable from any value: then all the
 * values are forgotten, see {@link #progressed()}. Objects created from values queue nothing to complete them: their
 * components are complete when they are created, see
 * {@link io.github.sugarcubes.cloner.CopyContext#copyComplete(Object)}.</p>
 *
 * @author Maxim Butov
 */
final class WalkMemo {

    /**
     * What a walk left incomplete in the objects reachable from a value.
     */
    static final class Entry {

        /**
         * Objects up the stack, not created from values, whose references the walk did not follow.
         */
        final CloneSlot[] busy;

        /**
         * Sets of the objects which the holes of the incomplete objects wait for.
         */
        final List<Set<CloneSlot>> blockers;

        /**
         * Creates the entry.
         *
         * @param busy objects up the stack whose references the walk did not follow
         * @param blockers sets of the objects which the holes wait for
         */
        Entry(CloneSlot[] busy, List<Set<CloneSlot>> blockers) {
            this.busy = busy;
            this.blockers = blockers;
        }

    }

    /**
     * What a walk finds for its entry, see {@link #entry()}.
     */
    static final class Notes {

        private final List<CloneSlot> busy = new ArrayList<>();

        /**
         * Objects which the holes of the incomplete objects met wait for, created on the first.
         */
        private Set<CloneSlot> blockers;

        private final List<Set<CloneSlot>> rememberedBlockers = new ArrayList<>();

        /**
         * Takes note of an incomplete object.
         *
         * @param slot slot of an incomplete object
         * @param walked whether its references are walked
         * @param fromValues whether the object is created from values: its components are complete when it is
         */
        void incomplete(CloneSlot slot, boolean walked, boolean fromValues) {
            CloneSlot[] holes = slot.getBlockers();
            if (holes.length != 0) {
                if (blockers == null) {
                    blockers = Collections.newSetFromMap(new IdentityHashMap<>());
                }
                Collections.addAll(blockers, holes);
            }
            if (!walked && !fromValues && slot.isBusyByCurrentThread()) {
                busy.add(slot);
            }
        }

        /**
         * Takes the entry of a value remembered which the walk has met.
         *
         * @param entry entry
         * @return the objects of the entry not up the stack any more, to walk
         */
        List<CloneSlot> remembered(Entry entry) {
            List<CloneSlot> done = new ArrayList<>();
            for (CloneSlot slot : entry.busy) {
                (slot.isBusyByCurrentThread() ? busy : done).add(slot);
            }
            for (Set<CloneSlot> set : entry.blockers) {
                if (!containsSame(rememberedBlockers, set)) {
                    rememberedBlockers.add(set);
                }
            }
            return done;
        }

        /**
         * Returns what the walk left incomplete.
         *
         * @return entry
         */
        Entry entry() {
            List<CloneSlot> stillBusy = new ArrayList<>();
            for (CloneSlot slot : busy) {
                if (slot.isBusyByCurrentThread() && !containsSame(stillBusy, slot)) {
                    stillBusy.add(slot);
                }
            }
            List<Set<CloneSlot>> sets = new ArrayList<>(rememberedBlockers);
            if (blockers != null) {
                sets.add(blockers);
            }
            return new Entry(stillBusy.toArray(new CloneSlot[0]), sets);
        }

        private static boolean containsSame(List<?> list, Object object) {
            for (Object element : list) {
                if (element == object) {
                    return true;
                }
            }
            return false;
        }

    }

    private final IdentityHashMap<CloneSlot, Entry> entries = new IdentityHashMap<>();

    /**
     * Number of the times the thread has queued work which could be reachable from any value, see
     * {@link #progressed()}.
     */
    private int progress;

    /**
     * {@link #progress} when {@link #entries} were found.
     */
    private int stamp;

    /**
     * The thread has queued a second phase or a task, not from a second phase: the values walked before may reach it.
     */
    void progressed() {
        progress++;
    }

    /**
     * Returns the number of the times the thread has queued work which could be reachable from any value: a walk
     * during which it changes is not remembered.
     *
     * @return number of times
     */
    int progress() {
        return progress;
    }

    /**
     * Returns what the walk of the value left incomplete.
     *
     * @param slot slot of a value
     * @return entry or {@code null}
     */
    Entry get(CloneSlot slot) {
        if (stamp != progress) {
            entries.clear();
            stamp = progress;
            return null;
        }
        return entries.isEmpty() ? null : entries.get(slot);
    }

    /**
     * Remembers what the walk of the value left incomplete.
     *
     * @param slot slot of the value
     * @param entry what the walk left incomplete
     */
    void put(CloneSlot slot, Entry entry) {
        if (stamp != progress) {
            entries.clear();
            stamp = progress;
        }
        entries.put(slot, entry);
    }

}
