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
    }

    @HotPath
    @Override
    void scheduleSecondPhase(CloneSlot slot) {
        queue.offer(slot);
    }

    @HotPath("the loop runs the second phases of all objects")
    @Override
    public void complete() throws Throwable {
        Deque<Object> queue = this.queue;
        Function<Deque<Object>, Object> poll = this.poll;
        for (Object next; (next = poll.apply(queue)) != null; ) {
            if (next instanceof CloneSlot) {
                CloneSlot slot = (CloneSlot) next;
                runSecondPhase(slot, slot.original);
            }
            else {
                ((Callable<?>) next).call();
            }
        }
    }

}
