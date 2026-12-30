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

import java.util.Arrays;
import java.util.IdentityHashMap;

/**
 * Slots whose clones a slot waits for, one entry per hole, in the order of adding. The holes are mostly filled in this
 * or in the reverse order, so an entry at either end is removed without moving the others: a list may wait for all of
 * its elements. Many entries removed in another order are only counted, and dropped together later.
 *
 * @author Maxim Butov
 */
final class Holes {

    private static final int INITIAL_SIZE = 2;

    /**
     * Number of the entries up to which an entry between the others is searched for and removed at once.
     */
    private static final int MAX_SEARCHED = 32;

    private CloneSlot[] slots = new CloneSlot[INITIAL_SIZE];

    /**
     * Index of the first entry.
     */
    private int from;

    /**
     * Index after the last entry.
     */
    private int to;

    /**
     * Numbers of the entries of {@link #slots} by slot which are removed, but not dropped yet; {@code null} if there
     * are none. The entries of a slot do not differ, so it does not matter which one is dropped.
     */
    private IdentityHashMap<CloneSlot, Integer> removed;

    /**
     * Sum of the numbers in {@link #removed}.
     */
    private int removedCount;

    boolean isEmpty() {
        return to - from == removedCount;
    }

    CloneSlot[] toArray() {
        dropRemoved();
        return Arrays.copyOfRange(slots, from, to);
    }

    /**
     * Adds an entry.
     *
     * @param slot slot whose clone is waited for
     */
    void add(CloneSlot slot) {
        if (to == slots.length) {
            slots = Arrays.copyOfRange(slots, from, from + Math.max(2 * (to - from), INITIAL_SIZE));
            to -= from;
            from = 0;
        }
        slots[to++] = slot;
    }

    /**
     * Removes an entry of the slot.
     *
     * @param slot slot whose clone has been set
     */
    void remove(CloneSlot slot) {
        if (isEmpty()) {
            return;
        }
        if (slots[from] == slot) {
            slots[from++] = null;
        }
        else if (slots[to - 1] == slot) {
            slots[--to] = null;
        }
        else if (to - from <= MAX_SEARCHED) {
            removeBetween(slot);
        }
        else {
            if (removed == null) {
                removed = new IdentityHashMap<>();
            }
            removed.merge(slot, 1, Integer::sum);
            removedCount++;
        }
        if (2 * removedCount > to - from) {
            dropRemoved();
        }
    }

    private void removeBetween(CloneSlot slot) {
        int index = to - 1;
        while (index > from && slots[index] != slot) {
            index--;
        }
        if (index > from) {
            System.arraycopy(slots, index + 1, slots, index, to - index - 1);
            slots[--to] = null;
        }
    }

    /**
     * Drops the entries which are only counted as removed.
     */
    private void dropRemoved() {
        if (removedCount == 0) {
            return;
        }
        int kept = from;
        for (int k = from; k < to; k++) {
            CloneSlot slot = slots[k];
            if (removed.computeIfPresent(slot, (key, count) -> count > 0 ? count - 1 : null) == null) {
                slots[kept++] = slot;
            }
        }
        Arrays.fill(slots, kept, to, null);
        to = kept;
        removed = null;
        removedCount = 0;
    }

}
