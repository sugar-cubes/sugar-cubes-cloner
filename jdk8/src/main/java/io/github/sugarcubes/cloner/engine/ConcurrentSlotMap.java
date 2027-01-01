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

import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Function;

import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Slot map for several threads: {@link IdentitySlotMap} segments, each guarded by its own lock, so a lookup allocates
 * nothing and threads rarely wait for each other. A segment is chosen by the high bits of the identity hash code, the
 * segment itself uses the low ones.
 */
@HotPath("every copied object is looked up")
final class ConcurrentSlotMap implements SlotMap {

    /**
     * Number of segments, a power of two: with more of them the threads meet at a segment less often, and the tables are
     * shorter.
     */
    private static final int SEGMENTS = 128;

    /**
     * Shift which leaves the bits of a segment index.
     */
    private static final int SHIFT = Integer.SIZE - Integer.numberOfTrailingZeros(SEGMENTS);

    /**
     * Initial capacity of a segment, a power of two.
     */
    private static final int SEGMENT_CAPACITY = 4;

    /**
     * Multiplier of the Fibonacci hashing: spreads the identity hash code over the high bits.
     */
    private static final int GOLDEN_RATIO = 0x9E3779B9;

    /**
     * The segments, each created with its first object: a small graph pays only for those which it uses.
     */
    private final AtomicReferenceArray<IdentitySlotMap> segments = new AtomicReferenceArray<>(SEGMENTS);

    private static int segmentIndex(Object original) {
        return (System.identityHashCode(original) * GOLDEN_RATIO) >>> SHIFT;
    }

    private IdentitySlotMap segment(Object original) {
        int index = segmentIndex(original);
        IdentitySlotMap segment = segments.get(index);
        return segment != null ? segment : createSegment(index);
    }

    private IdentitySlotMap createSegment(int index) {
        // another thread may be the first, then its segment is used
        segments.compareAndSet(index, null, new IdentitySlotMap(SEGMENT_CAPACITY));
        return segments.get(index);
    }

    @Override
    public CloneSlot get(Object original) {
        IdentitySlotMap segment = segments.get(segmentIndex(original));
        if (segment == null) {
            return null;
        }
        synchronized (segment) {
            return segment.get(original);
        }
    }

    @Override
    public CloneSlot getOrCreate(Object original, Function<Object, CloneSlot> factory) {
        IdentitySlotMap segment = segment(original);
        synchronized (segment) {
            return segment.getOrCreate(original, factory);
        }
    }

    @Override
    public void put(CloneSlot slot) {
        IdentitySlotMap segment = segment(slot.original);
        synchronized (segment) {
            segment.put(slot);
        }
    }

}
