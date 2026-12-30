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

import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Objects which a copier needs complete together with everything they reference, for one thread, see
 * {@link AbstractCopyContext#copyComplete(Object)}: a constructor of a record may read its components through. While a
 * copier waits for complete values, the second phases of the objects created, the incomplete objects met and the
 * tasks of {@link AbstractCopyContext#thenInvoke(java.util.concurrent.Callable)} (a custom copier which fills its
 * clone later, a copy constructor nested too deep) are collected here instead of being given to other threads, and
 * the thread which needs the values runs them, without recursion.
 *
 * @author Maxim Butov
 */
@HotPath("asked for every object created in two phases and every incomplete object met again")
final class DeepCompletion {

    /**
     * Created on the first copy of complete values: a context is created for every call of {@code clone()}.
     */
    private ArrayDeque<Object> slots;

    /**
     * Number of nested copies of complete values.
     */
    private int depth;

    /**
     * A completed object not known deeply complete was met in the current copy of complete values, see
     * {@link AbstractCopyContext#completeDeeply(CloneSlot)}.
     */
    boolean uncertain;

    /**
     * See {@link AbstractCopyContext#notDeepCount()}.
     */
    int notDeep;

    /**
     * Tells whether a copier waits for complete values.
     *
     * @return {@code true} while it waits
     */
    boolean isActive() {
        return depth != 0;
    }

    /**
     * Starts a copy of complete values.
     *
     * @return mark of the slots collected before, see {@link #next(int)}
     */
    int enter() {
        if (slots == null) {
            slots = new ArrayDeque<>();
        }
        depth++;
        return slots.size();
    }

    /**
     * Tells whether another copy of complete values encloses the current one.
     *
     * @return {@code true} if it is not the outermost
     */
    boolean isNested() {
        return depth > 1;
    }

    /**
     * Ends a copy of complete values. The slots left after the outermost one, after a failure, are dropped; what a nested
     * one leaves is for the enclosing one.
     *
     * @param mark mark returned by {@link #enter()}
     */
    void exit(int mark) {
        depth--;
        while (depth == 0 && slots.size() > mark) {
            slots.pollLast();
        }
    }

    /**
     * Collects a slot to complete or a task to run.
     *
     * @param work slot of an object which is not complete, or a {@link java.util.concurrent.Callable}
     */
    void add(Object work) {
        slots.addLast(work);
    }

    /**
     * Takes the next slot or task collected after the mark.
     *
     * @param mark mark returned by {@link #enter()}
     * @return slot or task, {@code null} if none is left
     */
    Object next(int mark) {
        return slots.size() > mark ? slots.pollLast() : null;
    }

}
