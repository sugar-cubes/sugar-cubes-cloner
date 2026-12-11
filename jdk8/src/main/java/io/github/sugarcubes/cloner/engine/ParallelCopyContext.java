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

import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.function.Predicate;

import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Copy context for parallel copying.
 *
 * @author Maxim Butov
 */
public class ParallelCopyContext extends AbstractCopyContext {

    /**
     * Tasks submitted to the executor.
     */
    private final ParallelTasks tasks;

    /**
     * Slot whose second phase the thread is running: a thread local of the context, it lives while the clone does.
     */
    @SuppressWarnings("ThreadLocalUsage")
    private final ThreadLocal<CloneSlot> owner = new ThreadLocal<>();

    /**
     * Types whose constants are registered as singletons. A type is added after the registration: until then every
     * thread which copies an object of the type registers them too (the registration is idempotent), so no thread goes
     * on before the constants are registered.
     */
    private final Set<Class<?>> typesWithConstants = ConcurrentHashMap.newKeySet();

    /**
     * Maximal time of a single wait, after which the waiting thread checks for a reference cycle again.
     */
    private static final long CYCLE_CHECK_INTERVAL_MILLIS = 100;

    /**
     * Slots which threads are waiting for.
     */
    private final Map<Thread, CloneSlot> waits = new ConcurrentHashMap<>();

    /**
     * Creates an instance.
     *
     * @param copierProvider copier provider
     * @param clones predefined cloned objects
     * @param executor executor service
     */
    public ParallelCopyContext(CopierProvider copierProvider, Map<Object, Object> clones, ExecutorService executor) {
        super(copierProvider, new ConcurrentSlotMap(), clones);
        this.tasks = new ParallelTasks(executor, slot -> runSecondPhase(slot, slot.original));
    }

    @Override
    void failure(Throwable e) {
        tasks.failure(e);
    }

    @HotPath
    @Override
    void registerConstants(Class<?> type) {
        if (!typesWithConstants.contains(type)) {
            registerConstantsOf(type);
            typesWithConstants.add(type);
        }
    }

    @HotPath
    @Override
    CloneSlot newSlot(Object original) {
        return new ConcurrentCloneSlot(original);
    }

    /**
     * Depth of nested copy constructors run by the thread.
     */
    private final ThreadLocal<int[]> constructionDepth = ThreadLocal.withInitial(() -> new int[1]);

    /**
     * Objects which the thread completes for a copier which needs complete values.
     */
    private final ThreadLocal<DeepCompletion> deepCompletion = ThreadLocal.withInitial(DeepCompletion::new);

    @HotPath
    @Override
    void met(CloneSlot slot) {
        DeepCompletion deep = deepCompletion.get();
        if (deep.isActive() && !slot.isCompleted()) {
            deep.add(slot);
        }
    }

    /**
     * While the thread copies complete values, it completes the objects it creates itself: another thread could
     * complete an object and leave the objects it references to others.
     */
    @HotPath
    @Override
    void scheduleSecondPhase(CloneSlot slot) throws Exception {
        DeepCompletion deep = deepCompletion.get();
        if (deep.isActive()) {
            deep.add(slot);
        }
        else {
            tasks.submitSecondPhase(slot);
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>The thread completes the objects it creates and the incomplete objects it meets while it copies the clone,
     * runs the tasks registered meanwhile, and waits for the objects other threads complete.</p>
     */
    @Override
    public <T> T copyComplete(T original) throws Exception {
        DeepCompletion deep = deepCompletion.get();
        int mark = deep.enter();
        try {
            T clone = copy(original);
            if (clone == null || clone == original) {
                return clone;
            }
            deep.add(slotOf(original));
            for (Object work; (work = deep.next(mark)) != null; ) {
                if (work instanceof CloneSlot) {
                    completeSlot((CloneSlot) work);
                }
                else {
                    ((Callable<?>) work).call();
                }
            }
            return clone;
        }
        finally {
            deep.exit(mark);
        }
    }

    @HotPath
    @Override
    int[] constructionDepth() {
        return constructionDepth.get();
    }

    @HotPath
    @Override
    CloneSlot getOwner() {
        return owner.get();
    }

    @HotPath
    @Override
    void setOwner(CloneSlot owner) {
        if (owner != null) {
            this.owner.set(owner);
        }
        else {
            this.owner.remove();
        }
    }

    /**
     * {@inheritDoc}
     *
     * <p>While the thread copies complete values, it runs the task itself, before the values are used: a task fills
     * an object which is complete for the context already (a custom copier which registers its clone and fills it
     * later) or creates one (a copy constructor nested too deep).</p>
     */
    @Override
    public void thenInvoke(Callable<?> task) throws Exception {
        DeepCompletion deep = deepCompletion.get();
        if (deep.isActive()) {
            deep.add(task);
        }
        else {
            tasks.submit(task);
        }
    }

    @Override
    public void complete() throws Throwable {
        tasks.awaitAll();
    }

    /**
     * {@inheritDoc}
     *
     * <p>A failure which the calling thread meets, in its own copying or while it waits for the tasks, stops the
     * copy.</p>
     */
    @Override
    <T> T copyGraph(T object) throws Throwable {
        try {
            return super.copyGraph(object);
        }
        catch (Throwable e) {
            throw tasks.failureOfClone(e);
        }
    }

    /**
     * Tells whether nobody completes the object any more: its copying or the copy has failed.
     */
    private boolean isAbandoned(CloneSlot slot) {
        return slot.isFailed() || !tasks.isActive();
    }

    /**
     * Waits for other threads; a thread which has to wait for something which in turn waits for this thread (through
     * busy threads, holes and waiting threads) has found a reference cycle which cannot be copied.
     */
    @Override
    boolean await(CloneSlot slot, Object original, Predicate<CloneSlot> ready) throws Exception {
        Thread current = Thread.currentThread();
        Map<Thread, CloneSlot> waits = this.waits;
        waits.put(current, slot);
        try {
            while (!ready.test(slot)) {
                if (isAbandoned(slot)) {
                    throw failed(original);
                }
                if (slot.isClaimable()) {
                    return true;
                }
                if (SlotDependencies.dependsOn(slot, current, waits)) {
                    return false;
                }
                CloneSlot unstarted = SlotDependencies.unstartedBlocker(slot);
                if (unstarted != null) {
                    // its creation is a task queued behind this thread, e.g. in an executor of one thread;
                    // while the thread creates the object, it does not wait: a thread which needs an object
                    // created here would find this one through the entry and take it for a reference cycle
                    waits.remove(current);
                    copy(unstarted.original);
                    waits.put(current, slot);
                    continue;
                }
                slot.awaitChange(ready, CYCLE_CHECK_INTERVAL_MILLIS);
            }
            return true;
        }
        catch (InterruptedException e) {
            // the code of a copier between here and clone() may wrap the exception: the flag tells of the interrupt
            current.interrupt();
            throw e;
        }
        finally {
            waits.remove(current);
        }
    }

}
