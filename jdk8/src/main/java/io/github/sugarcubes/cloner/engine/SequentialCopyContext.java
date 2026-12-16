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
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Function;

import io.github.sugarcubes.cloner.TraversalAlgorithm;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Copy context for sequential copying.
 *
 * @author Maxim Butov
 */
public class SequentialCopyContext extends AbstractSingleThreadCopyContext {

    /**
     * Queue of actions to complete copying: tasks, and slots whose second phases are to run, queued themselves, not
     * as tasks which run them.
     */
    private final Deque<Object> queue = new ArrayDeque<>();

    /**
     * Poll method for {@link #queue}.
     * Depending on traversal algorithm can be {@link Deque#pollLast()} or {@link Deque#pollFirst()}.
     */
    private final Function<Deque<Object>, Object> poll;

    /**
     * Number of nested copies of complete values, see {@link #copyComplete(Object)}.
     */
    private int completing;

    /**
     * A completed object not known deeply complete was met in the current copy of complete values: the value is
     * walked, see {@link #completeDeeply(CloneSlot)}.
     */
    private boolean uncertain;

    /**
     * See {@link #notDeepCount()}.
     */
    private int notDeep;

    /**
     * Creates an object instance.
     *
     * @param copierProvider copier provider
     * @param clones predefined cloned objects
     * @param traversalAlgorithm traversal algorithm
     */
    public SequentialCopyContext(CopierProvider copierProvider, Map<Object, Object> clones, TraversalAlgorithm traversalAlgorithm) {
        this(copierProvider, clones, traversalAlgorithm, new TypeTables());
    }

    /**
     * Creates the context of a copy of a cloner.
     *
     * @param copierProvider copier provider
     * @param clones predefined clones
     * @param traversalAlgorithm traversal algorithm
     * @param tables tables of types of the cloner
     */
    SequentialCopyContext(CopierProvider copierProvider, Map<Object, Object> clones,
        TraversalAlgorithm traversalAlgorithm, TypeTables tables) {
        super(copierProvider, clones, tables);
        this.poll = getPollMethod(traversalAlgorithm);
    }

    /**
     * Returns queue poll method for traversal algorithm.
     *
     * @param <T> queue item type
     * @param traversalAlgorithm traversal algorithm
     * @return queue poll method
     */
    private <T> Function<Deque<T>, T> getPollMethod(TraversalAlgorithm traversalAlgorithm) {
        switch (traversalAlgorithm) {
            case DEPTH_FIRST:
                return Deque::pollLast;
            case BREADTH_FIRST:
                return Deque::pollFirst;
            default:
                throw Checks.mustNotHappen();
        }
    }

    @HotPath
    @Override
    public void thenInvoke(Callable<?> task) throws Exception {
        queue.offer(task);
        // work queued by a second phase is reachable through its object, which is up the stack, see WalkMemo
        if (walkMemo != null && getOwner() == null) {
            walkMemo.progressed();
        }
    }

    @HotPath
    @Override
    void scheduleSecondPhase(CloneSlot slot) {
        queue.offer(slot);
        if (walkMemo != null && getOwner() == null) {
            walkMemo.progressed();
        }
    }

    @HotPath("the loop runs the second phases of all objects")
    @Override
    public void complete() throws Throwable {
        Deque<Object> queue = this.queue;
        Function<Deque<Object>, Object> poll = this.poll;
        for (Object next; (next = poll.apply(queue)) != null; ) {
            run(next);
        }
    }

    @HotPath
    private void run(Object next) throws Exception {
        if (next instanceof CloneSlot) {
            CloneSlot slot = (CloneSlot) next;
            runSecondPhase(slot, slot.original);
        }
        else {
            ((Callable<?>) next).call();
        }
    }

    @HotPath
    @Override
    void met(CloneSlot slot) {
        if (completing != 0 && !slot.isDeeplyCompleted()) {
            if (!slot.isCompleted()) {
                queue.offer(slot);
            }
            // completed before, being completed up the stack, or waiting for a hole which the queue does not fill,
            // e.g. a record given to the driver: what it references may wait
            uncertain = true;
        }
    }

    @HotPath
    @Override
    int notDeepCount() {
        return notDeep;
    }

    /**
     * {@inheritDoc}
     *
     * <p>The objects created while the clone is copied are queued after the mark taken before, the incomplete objects
     * met are queued there again: they are completed before the clone is returned, the rest of the queue waits.</p>
     */
    @HotPath
    @Override
    public <T> T copyComplete(T original) throws Exception {
        Deque<Object> queue = this.queue;
        int mark = queue.size();
        boolean outerUncertain = uncertain;
        int notDeepBefore = notDeep;
        uncertain = false;
        completing++;
        try {
            T clone = copy(original);
            if (clone == null || clone == original) {
                return clone;
            }
            while (queue.size() > mark) {
                run(queue.pollLast());
            }
            CloneSlot slot = slotOf(original);
            completeSlot(slot);
            completeDeeply(slot, uncertain, notDeepBefore);
            return clone;
        }
        finally {
            completing--;
            // what was met inside was met by the enclosing copy too
            uncertain |= outerUncertain;
        }
    }

    /**
     * Makes the value deeply complete after its objects created or met here are complete: known so if nothing met was
     * completed before and not known deeply complete, walked otherwise, see {@link #completeDeeply(CloneSlot)}.
     */
    @HotPath
    private void completeDeeply(CloneSlot slot, boolean metUncertain, int notDeepBefore) throws Exception {
        if (slot.isCompleted() && !slot.isDeeplyCompleted()) {
            if (metUncertain) {
                // also what it references and was copied before, waiting in the queue below the mark
                completeDeeply(slot);
            }
            else if (notDeep == notDeepBefore) {
                slot.deeplyCompleted();
            }
        }
        if (!slot.isDeeplyCompleted()) {
            notDeep++;
        }
    }

}
