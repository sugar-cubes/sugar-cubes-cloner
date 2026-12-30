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
import java.util.Collection;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;

import io.github.sugarcubes.cloner.engine.ValuesDriver.Frame;

/**
 * Frames of the objects given to a {@link ValuesDriver} by second phases, until they start.
 *
 * @author Maxim Butov
 */
final class GivenFrames {

    /**
     * Frames not active yet, by their originals.
     */
    private final IdentityHashMap<Object, Frame> deferred = new IdentityHashMap<>();

    /**
     * Originals of {@link #deferred} in the order they came. A run of the driver nested in a frame activates only those
     * which came during it, see {@link #activateSince(int, Deque)}.
     */
    private final ArrayList<Object> order = new ArrayList<>();

    /**
     * Active frames which wait under the top of the stack of the driver and have not started, by their originals: the
     * frame on top may need them before.
     */
    private final IdentityHashMap<Object, Frame> waiting = new IdentityHashMap<>();

    /**
     * Adds a frame, not active.
     *
     * @param frame frame
     */
    void add(Frame frame) {
        deferred.put(frame.original, frame);
        order.add(frame.original);
    }

    /**
     * Tells whether the object is given to the driver and has not been started.
     *
     * @param slot slot
     * @return {@code true} if there is a frame of the object
     */
    boolean has(CloneSlot slot) {
        return deferred.containsKey(slot.original) || waiting.containsKey(slot.original);
    }

    /**
     * Removes the frame of the object: the caller starts it, or its object is not created by it any more.
     *
     * @param original object
     * @return frame or {@code null}
     */
    Frame take(Object original) {
        Frame frame = deferred.remove(original);
        return frame != null ? frame : waiting.remove(original);
    }

    /**
     * Returns the frame of the object.
     *
     * @param original object
     * @return frame or {@code null}
     */
    Frame get(Object original) {
        Frame frame = deferred.get(original);
        return frame != null ? frame : waiting.get(original);
    }

    /**
     * Makes the frame active, if it is not: the caller puts it on the stack.
     *
     * @param frame frame
     */
    void activate(Frame frame) {
        if (deferred.remove(frame.original) != null) {
            waiting.put(frame.original, frame);
        }
    }

    /**
     * Returns the count to tell later which frames came after now.
     *
     * @return count
     */
    int count() {
        return order.size();
    }

    /**
     * Tells whether there are frames which came after the count, not active yet.
     *
     * @param count {@link #count()} of that moment
     * @return {@code true} if there are
     */
    boolean hasSince(int count) {
        for (int k = order.size() - 1; k >= count; k--) {
            if (deferred.containsKey(order.get(k))) {
                return true;
            }
            order.remove(k);
        }
        return false;
    }

    /**
     * Makes the frames which came after the count active and pushes them on the stack.
     *
     * @param count {@link #count()} of that moment
     * @param stack frames of the driver
     */
    void activateSince(int count, Deque<Frame> stack) {
        List<Object> since = order.subList(count, order.size());
        for (Object original : since) {
            Frame frame = deferred.remove(original);
            if (frame != null) {
                stack.push(frame);
                waiting.put(original, frame);
            }
        }
        since.clear();
    }

    /**
     * Returns the frames which are not active.
     *
     * @return frames
     */
    Collection<Frame> notActive() {
        return deferred.values();
    }

    void clear() {
        deferred.clear();
        order.clear();
        waiting.clear();
    }

}
