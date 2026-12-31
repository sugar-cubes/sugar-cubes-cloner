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
     * What the context does for the work of the copy.
     */
    private final Host host = new Host();

    /**
     * The work of the copy.
     */
    private final ParallelTasks tasks;

    /**
     * What the context keeps for a thread which copies.
     */
    private static final class ThreadState {

        /**
         * Slot whose second phase the thread is running.
         */
        CloneSlot owner;

        /**
         * Depth of the objects created whole nested in each other by the thread, see
         * {@link ParallelCopyContext#constructionDepth()}.
         */
        final int[] constructionDepth = new int[1];

        /**
         * Driver of the objects created from values without recursion by the thread, see
         * {@link ParallelCopyContext#getDriver()}.
         */
        ValuesDriver driver;

        /**
         * Objects which the thread completes for a copier which needs complete values.
         */
        final DeepCompletion deep = new DeepCompletion();

        /**
         * The work which the thread does itself unless it gives it to the other threads, see {@link ParallelTasks}.
         */
        final ParallelTasks.LocalWork work = new ParallelTasks.LocalWork();

        /**
         * The last type whose constants the thread has found registered, see
         * {@link ParallelCopyContext#registerConstants(Class)}.
         */
        Class<?> registeredType;

        /**
         * The last failure met by the thread, see {@link ParallelCopyContext#getFailure()}.
         */
        CopyFailure failure;

    }

    /**
     * The state of every thread which copies: one thread local of the context, it lives while the clone does.
     */
    @SuppressWarnings("ThreadLocalUsage")
    private final ThreadLocal<ThreadState> threadStates = ThreadLocal.withInitial(ThreadState::new);

    /**
     * Types whose constants are registered as singletons. A type is added after the registration: until then every
     * thread which copies an object of the type registers them too (the registration is idempotent), so no thread goes
     * on before the constants are registered.
     */
    private final Set<Class<?>> typesWithConstants = ConcurrentHashMap.newKeySet();

    private final ThreadWaits waits = new ThreadWaits();

    /**
     * Creates an instance.
     *
     * @param copierProvider copier provider
     * @param clones predefined cloned objects
     * @param executor executor service
     */
    public ParallelCopyContext(CopierProvider copierProvider, Map<Object, Object> clones, ExecutorService executor) {
        super(copierProvider, new ConcurrentSlotMap(), clones);
        this.tasks = new ParallelTasks(executor, host);
    }

    @Override
    void failure(Object original, Throwable e) {
        super.failure(original, e);
        tasks.failure(getFailure());
    }

    /**
     * The thread remembers the last type it has found registered: the objects of a graph are mostly of a few types,
     * often of one type in a row.
     */
    @HotPath
    @Override
    void registerConstants(Class<?> type) {
        ThreadState state = threadStates.get();
        if (state.registeredType != type) {
            if (!typesWithConstants.contains(type)) {
                registerConstantsOf(type);
                typesWithConstants.add(type);
            }
            state.registeredType = type;
        }
    }

    /**
     * What the context does for the work of the copy.
     */
    private final class Host implements ParallelTasks.Host {

        @HotPath
        @Override
        public void runSecondPhase(CloneSlot slot) throws Exception {
            ParallelCopyContext.this.runSecondPhase(slot, slot.original);
        }

        @Override
        public Throwable toThrow(Throwable e) {
            return ParallelCopyContext.this.toThrow(e);
        }

        @Override
        public ParallelTasks.LocalWork enter() {
            ParallelTasks.LocalWork work = threadStates.get().work;
            work.depth++;
            return work;
        }

        @Override
        public void leave() {
            // the state is removed when the outermost work ends, so that a thread of the executor neither keeps it nor
            // collects stale entries of the thread locals of earlier copies
            if (--threadStates.get().work.depth == 0) {
                threadStates.remove();
            }
        }

    }

    @HotPath
    @Override
    CloneSlot newSlot(Object original) {
        return new ConcurrentCloneSlot(original);
    }

    @HotPath
    @Override
    void met(CloneSlot slot) {
        DeepCompletion deep = threadStates.get().deep;
        if (deep.isActive()) {
            if (!slot.isCompleted()) {
                deep.add(slot);
            }
            // another thread may complete it, and what it references is completed by the other threads
            if (!slot.isDeeplyCompleted()) {
                deep.uncertain = true;
            }
        }
    }

    @HotPath
    @Override
    int notDeepCount() {
        return threadStates.get().deep.notDeep;
    }

    /**
     * While the thread copies complete values, it completes the objects it creates itself: another thread could
     * complete an object and leave the objects it references to others.
     */
    @HotPath
    @Override
    void scheduleSecondPhase(CloneSlot slot) throws Exception {
        ThreadState state = threadStates.get();
        if (state.deep.isActive()) {
            state.deep.add(slot);
        }
        else {
            tasks.schedule(slot, state.work);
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
        ThreadState state = threadStates.get();
        DeepCompletion deep = state.deep;
        int mark = deep.enter();
        boolean done = false;
        boolean outerUncertain = deep.uncertain;
        int notDeepBefore = deep.notDeep;
        deep.uncertain = false;
        try {
            T clone = copy(original);
            if (clone != null && clone != original) {
                CloneSlot slot = slotOf(original);
                deep.add(slot);
                completeCollected(deep, mark);
                completeReferenced(slot, deep, mark, notDeepBefore);
            }
            done = true;
            return clone;
        }
        finally {
            if (!done) {
                // the object which needs the value is created later, or a copier of the user catches the failure:
                // what is created already goes on
                leaveCollected(state, mark);
            }
            deep.exit(mark);
            deep.uncertain |= outerUncertain;
        }
    }

    /**
     * Completes also what the completed object references and other threads, or this one, copied before.
     */
    private void completeReferenced(CloneSlot slot, DeepCompletion deep, int mark, int notDeepBefore)
        throws Exception {
        if (slot.isCompleted() && !slot.isDeeplyCompleted()) {
            if (deep.uncertain) {
                // the second phases and the tasks of the objects which the walk creates are collected too
                completeDeeply(slot);
                completeCollected(deep, mark);
            }
            else if (deep.notDeep == notDeepBefore) {
                slot.deeplyCompleted();
            }
        }
        if (!slot.isDeeplyCompleted()) {
            deep.notDeep++;
        }
    }

    /**
     * Leaves the slots and the tasks collected after the mark to the enclosing copy of complete values, or to all the
     * threads if there is none.
     */
    private void leaveCollected(ThreadState state, int mark) {
        for (Object work; !state.deep.isNested() && (work = state.deep.next(mark)) != null; ) {
            tasks.schedule(work, state.work);
        }
    }

    /**
     * Completes the slots and runs the tasks collected after the mark, see {@link DeepCompletion}.
     */
    private void completeCollected(DeepCompletion deep, int mark) throws Exception {
        for (Object work; (work = deep.next(mark)) != null; ) {
            if (work instanceof CloneSlot) {
                CloneSlot slot = (CloneSlot) work;
                // another thread has completed the object or runs its second phase: what it references was created
                // and collected by that thread, not by this one, so the value is walked
                if (slot.isCompleted() ? !slot.isDeeplyCompleted() : !runSecondPhase(slot, slot.original)) {
                    deep.uncertain = true;
                }
                completeSlot(slot);
            }
            else {
                ((Callable<?>) work).call();
            }
        }
    }

    @HotPath
    @Override
    int[] constructionDepth() {
        return threadStates.get().constructionDepth;
    }

    @Override
    CopyFailure getFailure() {
        return threadStates.get().failure;
    }

    @Override
    void setFailure(CopyFailure failure) {
        threadStates.get().failure = failure;
    }

    @Override
    ValuesDriver getDriver() {
        return threadStates.get().driver;
    }

    @Override
    void setDriver(ValuesDriver driver) {
        threadStates.get().driver = driver;
    }

    @HotPath
    @Override
    CloneSlot getOwner() {
        return threadStates.get().owner;
    }

    @HotPath
    @Override
    void setOwner(CloneSlot owner) {
        threadStates.get().owner = owner;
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
        ThreadState state = threadStates.get();
        if (state.deep.isActive()) {
            state.deep.add(task);
        }
        else {
            tasks.schedule(task, state.work);
        }
    }

    @Override
    public void complete() throws Throwable {
        tasks.awaitAll(threadStates.get().work);
    }

    /**
     * {@inheritDoc}
     *
     * <p>A failure which the calling thread meets, in its own copying or while it waits for the helpers, stops the
     * copy.</p>
     */
    @Override
    <T> T copyGraph(T object) throws Throwable {
        host.enter();
        try {
            return super.copyGraph(object);
        }
        catch (Throwable e) {
            throw tasks.failureOfClone(e);
        }
        finally {
            tasks.finish();
            host.leave();
        }
    }

    /**
     * Tells whether nobody completes the object any more: its copying or the copy has failed.
     */
    private boolean isAbandoned(CloneSlot slot) {
        return slot.isFailed() || !tasks.isActive();
    }

    /**
     * {@inheritDoc}
     *
     * <p>The threads which wait for the object, also through others, look for a reference cycle again.</p>
     */
    @Override
    PostponedException postpone(CloneSlot slot, CloneSlot blocker) throws Exception {
        PostponedException exception = super.postpone(slot, blocker);
        waits.wakeAll();
        return exception;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Created from the queue of the thread, by this or another one. A thread which waits for the object may create it
     * itself.</p>
     */
    @Override
    void scheduleCreation(CloneSlot slot) {
        Callable<?> creation = () -> createPostponed(slot);
        tasks.schedule(creation, threadStates.get().work);
        waits.wakeAll();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Only a deeply complete one: other threads complete what the object references.</p>
     */
    @Override
    boolean isSettled(CloneSlot slot) {
        return slot.isDeeplyCompleted();
    }

    private void checkNotAbandoned(CloneSlot slot, Object original) {
        if (isAbandoned(slot)) {
            throw failed(original);
        }
    }

    /**
     * The thread cannot wait for the slot: it needs an object which the driver of the thread creates before the object
     * being copied now, or it is a reference cycle.
     */
    private boolean givesWay(CloneSlot awaited, CloneSlot idle) {
        return idle != null ? getDriver().raiseIdle(idle) : waits.isCycle(awaited);
    }

    /**
     * Before the thread waits for the slot, it creates an object which the slot depends on: the idle one, or one which
     * nobody has started, e.g. whose creation is a task in the queue of another thread, which waits for this one. An
     * object which only other threads wait for is given back to them.
     *
     * @return {@code false} if there is none
     */
    private boolean createdOther(CloneSlot awaited, CloneSlot idle) throws Exception {
        CloneSlot other = idle != null ? idle : SlotDependencies.unstartedBlocker(awaited);
        if (other == null) {
            return gaveBackIdle();
        }
        if (idle == null && isGivenToDriver(other)) {
            return true;
        }
        // while the thread creates the object, it does not wait: a thread which needs an object created here would
        // find this one through the entry and take it for a reference cycle
        waits.finish();
        if (idle != null) {
            getDriver().createIdle(idle);
        }
        else {
            createPostponed(other);
        }
        waits.start(awaited);
        return true;
    }

    private boolean gaveBackIdle() throws Exception {
        ValuesDriver driver = getDriver();
        CloneSlot idle = driver != null ? waits.idleOfAny(driver) : null;
        if (idle == null) {
            return false;
        }
        driver.giveBack(idle);
        return true;
    }

    /**
     * Waits for other threads; a thread which has to wait for something which in turn waits for this thread (through
     * busy threads, holes and waiting threads), or for postponed objects which wait for each other, has found a
     * reference cycle.
     */
    @Override
    boolean await(CloneSlot slot, Object original, Predicate<CloneSlot> ready) throws Exception {
        waits.start(slot);
        try {
            waits.wakeForIdle(slot);
            while (!ready.test(slot)) {
                int seen = waits.wakeUps();
                checkNotAbandoned(slot, original);
                if (slot.isClaimable()) {
                    return true;
                }
                ValuesDriver driver = getDriver();
                CloneSlot idle = driver != null ? waits.idleOf(slot, driver) : null;
                if (givesWay(slot, idle)) {
                    // what the thread copies now goes on after the idle object. In a cycle the other threads go on
                    // while the walk reads them: the slot may be ready by now, e.g. created and then taken by its
                    // second phase which waits for this thread
                    return ready.test(slot);
                }
                if (!createdOther(slot, idle)) {
                    // the work of this thread may be what the other threads wait for
                    tasks.shareAll(threadStates.get().work);
                    waits.awaitChange(slot, ready, seen);
                }
            }
            return true;
        }
        catch (InterruptedException e) {
            // the code of a copier between here and clone() may wrap the exception: the flag tells of the interrupt
            Thread.currentThread().interrupt();
            throw e;
        }
        finally {
            waits.finish();
        }
    }

}
