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

/**
 * Slots whose clones a slot waits for, one entry per hole, in the order of adding. The holes are mostly filled in this
 * or in the reverse order, so an entry at either end is removed without moving the others: a list may wait for all of
 * its elements.
 *
 * @author Maxim Butov
 */
final class Holes {

    private static final int INITIAL_SIZE = 2;

    private CloneSlot[] slots = new CloneSlot[INITIAL_SIZE];

    /**
     * Index of the first entry.
     */
    private int from;

    /**
     * Index after the last entry.
     */
    private int to;

    boolean isEmpty() {
        return from == to;
    }

    CloneSlot[] toArray() {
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
        if (slots[from] == slot) {
            slots[from++] = null;
            return;
        }
        int index = to - 1;
        while (index > from && slots[index] != slot) {
            index--;
        }
        if (index > from) {
            System.arraycopy(slots, index + 1, slots, index, to - index - 1);
            slots[--to] = null;
        }
    }

}
