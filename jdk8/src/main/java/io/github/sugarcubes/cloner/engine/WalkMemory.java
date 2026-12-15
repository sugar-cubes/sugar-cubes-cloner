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
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/**
 * What the walks of {@link AbstractCopyContext#completeDeeply(CloneSlot)} of one thread have found, so that a walk
 * does not walk again what an earlier one has completed. An object is settled when it is complete and everything
 * reachable from it is deeply complete, settled, or incomplete because it waits for an object being created up the
 * stack of the thread (a reference cycle through an object created from values): the latter are the frontier. A walk
 * which meets a settled object does not walk it again, it walks the objects of the frontier which have been
 * completed since, as everything new reachable from a settled object is reachable through them. E.g. the children of
 * a node, each with a record which references the node: every record walks the node, which waits for the child being
 * copied, and without the memory every record would walk all the children again.
 *
 * @author Maxim Butov
 */
final class WalkMemory {

    /**
     * Settled objects.
     */
    final Set<CloneSlot> settled = newSet();

    /**
     * The slots are single-thread ones, which tell the memory when they are completed: see
     * {@link CloneSlot#watchCompletion(WalkMemory)}. Otherwise the frontier is searched for them.
     */
    private final boolean watched;

    /**
     * Incomplete objects found by the walks, to walk when they are complete.
     */
    private final Set<CloneSlot> frontier = newSet();

    /**
     * Objects of the frontier completed since the last walk which has met a settled object.
     */
    private List<CloneSlot> completed = new ArrayList<>();

    /**
     * Creates the memory.
     *
     * @param watched whether the slots tell the memory when they are completed
     */
    WalkMemory(boolean watched) {
        this.watched = watched;
    }

    /**
     * Adds an incomplete object to the frontier.
     *
     * @param slot slot of the object
     */
    void addFrontier(CloneSlot slot) {
        if (frontier.add(slot) && watched) {
            slot.watchCompletion(this);
        }
    }

    /**
     * An object of the frontier is completed, see {@link CloneSlot#tellWatcher()}.
     *
     * @param slot slot of the object
     */
    void completed(CloneSlot slot) {
        frontier.remove(slot);
        completed.add(slot);
    }

    /**
     * Takes the objects of the frontier which have been completed.
     *
     * @return completed objects of the frontier
     */
    List<CloneSlot> takeCompleted() {
        if (!watched) {
            for (Iterator<CloneSlot> iterator = frontier.iterator(); iterator.hasNext(); ) {
                CloneSlot slot = iterator.next();
                if (slot.isCompleted()) {
                    completed.add(slot);
                    iterator.remove();
                }
            }
        }
        List<CloneSlot> taken = completed;
        completed = new ArrayList<>();
        return taken;
    }

    private static Set<CloneSlot> newSet() {
        return Collections.newSetFromMap(new IdentityHashMap<>());
    }

}
