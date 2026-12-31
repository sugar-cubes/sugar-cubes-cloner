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
import java.util.Queue;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.LockSupport;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * The work of a parallel copy and the owner of its state. The work is the second phases of the objects and the tasks
 * of the copiers. A thread does the work it makes itself, from a queue of its own, newest first, as the sequential
 * mode does. While another thread has nothing to do, it gives the older half of its queue, the largest parts of the
 * graph left, to the others as a batch; the thread which takes the batch gives half of it away again if others still
 * have nothing to do, so a large flat part of the graph, e.g. the elements of a long list, is shared in a few steps.
 * A helper is a task of the executor which takes the shared batches; without work it sleeps until a batch is shared
 * or the copy ends. The thread which clones works too: it does its own work and the shared work, and waits only for
 * the work which helpers have taken.
 *
 * <p>The copy runs until it fails or the thread which clones is interrupted. Then it stops: no work starts, the waits
 * for objects of other threads end, and after a failure {@code clone()} waits for the running helpers before it
 * throws, so nothing copies in the background afterwards. After an interrupt it throws at once, as the interrupt
 * asks: a running helper ends with the object it copies. The copy throws the first failure which is a cause, not a
 * failure because of another one.</p>
 *
 * @author Maxim Butov
 */
final class ParallelTasks {

    /**
     * What the context does for the work.
     */
    interface Host {

        /**
         * Runs the second phase of an object unless another thread has taken it.
         *
         * @param slot slot of the object
         * @throws Exception a failure of a copier
         */
        void runSecondPhase(CloneSlot slot) throws Exception;

        /**
         * Returns what {@code clone()} throws for an exception met by the current thread.
         *
         * @param e exception
         * @return exception which names the object that could not be copied
         */
        Throwable toThrow(Throwable e);

        /**
         * The current thread starts to work for the copy.
         *
         * @return the queue of the work of the thread
         */
        LocalWork enter();

        /**
         * The current thread ends its work for the copy, see {@link #enter()}.
         */
        void leave();

    }

    /**
     * The queue of the work of a thread.
     */
    static final class LocalWork extends ArrayDeque<Object> {

        private static final long serialVersionUID = 1L;

        /**
         * Work scheduled or done by the thread since it last gave work away, see {@link #SHARE_GAP}.
         */
        int sinceShare;

        /**
         * Number of nested works of the thread for the copy, see {@link Host#enter()}.
         */
        int depth;

    }

    /**
     * Least work a thread schedules or does between two gifts of work to helpers without work: the wake of a helper
     * costs far more than the copy of a small object, a thread which fills a long list of them would give one or two
     * objects at a time to helpers which are done with them at once. Within the gap the queue of such a thread grows,
     * so it gives many; in a tree the oldest work in the queue is a large subtree anyway.
     */
    private static final int SHARE_GAP = 64;

    /**
     * How often the thread which clones looks whether the running helpers have ended, after a failure.
     */
    private static final long STOPPED_CHECK_INTERVAL_NANOS = 1_000_000;

    /**
     * Longest wait of a thread for work: it is woken when work is shared or the copy ends, this only bounds a wait
     * which missed the wake.
     */
    private static final long WAIT_INTERVAL_NANOS = 10_000_000;

    private final ExecutorService executor;

    private final Host host;

    /**
     * Most helpers at once: the threads of the executor.
     */
    private final int maxHelpers;

    /**
     * Tasks of the helpers given to the executor, which drop the copy when it ends, see {@link ParallelHelper}.
     */
    private final Queue<ParallelHelper> submitted = new ConcurrentLinkedQueue<>();

    /**
     * Helpers which are running: counted when they start and when they end, also those which start after the copy
     * has ended and do nothing.
     */
    private final LongAdder running = new LongAdder();

    /**
     * Helpers submitted which have not ended.
     */
    private final AtomicInteger helpers = new AtomicInteger();

    /**
     * Helpers without work.
     */
    private final AtomicInteger idle = new AtomicInteger();

    /**
     * The threads of the helpers without work, woken one per shared batch.
     */
    private final Queue<Thread> sleepers = new ConcurrentLinkedQueue<>();

    /**
     * Work given to the other threads, in batches: slots whose second phase is to run and tasks.
     */
    private final Queue<Object[]> shared = new ConcurrentLinkedQueue<>();

    /**
     * Batches of shared work which are not done yet, with the work they have made.
     */
    private final AtomicInteger outstanding = new AtomicInteger();

    /**
     * The thread which clones while it waits for the helpers.
     */
    private volatile Thread waiter;

    /**
     * Cleared when the copy fails or is interrupted: no work starts, the waits for other threads end.
     */
    private volatile boolean active = true;

    /**
     * Set when the copy has ended: the helpers leave.
     */
    private volatile boolean finished;

    /**
     * The first failure of a helper, which the thread that clones throws.
     */
    private final AtomicReference<Throwable> helperFailure = new AtomicReference<>();

    /**
     * The first failure which is a cause: a copy waiting for a failed object may fail first.
     */
    private final AtomicReference<CopyFailure> firstFailure = new AtomicReference<>();

    /**
     * Creates the work of a copy.
     *
     * @param executor executor of the helpers
     * @param host what the context does for the work
     */
    ParallelTasks(ExecutorService executor, Host host) {
        this.executor = executor;
        this.host = host;
        this.maxHelpers = threadsOf(executor);
    }

    /**
     * Returns the number of the threads of the executor, the number of the processors if it is unknown.
     */
    private static int threadsOf(ExecutorService executor) {
        int processors = Runtime.getRuntime().availableProcessors();
        if (executor instanceof ForkJoinPool) {
            return Math.max(1, ((ForkJoinPool) executor).getParallelism());
        }
        if (executor instanceof ThreadPoolExecutor) {
            ThreadPoolExecutor pool = (ThreadPoolExecutor) executor;
            return Math.max(1, Math.max(pool.getCorePoolSize(), Math.min(pool.getMaximumPoolSize(), processors)));
        }
        return processors;
    }

    /**
     * Schedules the second phase of an object or a task in the queue of the current thread.
     *
     * @param work slot of an object whose second phase is to run, or a {@link Callable}
     * @param local the queue of the current thread
     */
    @HotPath
    void schedule(Object work, LocalWork local) {
        local.addFirst(work);
        offerWork(local);
    }

    /**
     * Gives the older half of the queue of the current thread to the other threads if fewer helpers run than the
     * executor has threads, or if a helper has nothing to do, then not sooner than {@link #SHARE_GAP} after the last
     * time.
     */
    @HotPath
    private void offerWork(LocalWork local) {
        int size = local.size();
        if (size > 1 && (helpers.get() < maxHelpers || (++local.sinceShare >= SHARE_GAP && idle.get() != 0))) {
            local.sinceShare = 0;
            share(local, size >> 1);
        }
    }

    /**
     * Gives all the work of the queue of the current thread to the other threads: the thread is going to wait, and
     * a task in its queue may be what the others wait for.
     *
     * @param local the queue of the current thread
     */
    void shareAll(LocalWork local) {
        if (!local.isEmpty()) {
            share(local, local.size());
        }
    }

    /**
     * Gives the oldest work of the queue to the other threads as a batch: wakes a helper without work, or starts one
     * if fewer run than the executor has threads.
     *
     * @param local the queue of the current thread
     * @param count number of pieces of work to give
     */
    private void share(LocalWork local, int count) {
        Object[] batch = new Object[count];
        for (int k = 0; k < count; k++) {
            batch[k] = local.pollLast();
        }
        // counted first: a helper which ends a batch must not see the work done
        outstanding.incrementAndGet();
        shared.offer(batch);
        wake(waiter);
        if (!wake(sleepers.poll())) {
            startHelper();
        }
    }

    /**
     * Starts a helper if fewer run than the executor has threads.
     */
    private void startHelper() {
        for (int count; (count = helpers.get()) < maxHelpers; ) {
            if (helpers.compareAndSet(count, count + 1)) {
                ParallelHelper helper = new ParallelHelper(this);
                submitted.add(helper);
                try {
                    executor.execute(helper);
                }
                catch (RejectedExecutionException e) {
                    // a helper is an offer of work: the work stays shared, the thread which clones does it
                    helpers.decrementAndGet();
                    submitted.remove(helper);
                }
                return;
            }
        }
    }

    /**
     * Wakes the thread if there is one.
     *
     * @return {@code true} if there was a thread
     */
    private static boolean wake(Thread thread) {
        if (thread == null) {
            return false;
        }
        LockSupport.unpark(thread);
        return true;
    }

    /**
     * Tells whether the copy runs: a wait for an object of another thread ends when it has stopped.
     *
     * @return {@code false} after a failure or an interrupt
     */
    @HotPath
    boolean isActive() {
        return active;
    }

    /**
     * The task of a helper: does the shared work and sleeps without work until the copy ends. A thread of the
     * executor which is interrupted leaves. A helper run by a thread which already works for the copy, by an executor
     * which runs a task in the thread that submits it, leaves at once: the work it would wait for is up its stack.
     */
    void help() {
        running.increment();
        Thread current = Thread.currentThread();
        LocalWork local = host.enter();
        try {
            while (local.depth == 1 && active && !finished && !current.isInterrupted()) {
                Object[] batch = shared.poll();
                if (batch != null) {
                    doShared(batch, local);
                }
                else {
                    sleep(current);
                }
            }
        }
        finally {
            helpers.decrementAndGet();
            host.leave();
            running.decrement();
        }
    }

    /**
     * Sleeps until work is shared or the copy ends.
     */
    private void sleep(Thread current) {
        idle.incrementAndGet();
        sleepers.offer(current);
        try {
            // a batch shared before this helper was listed woke nobody
            if (shared.isEmpty() && active && !finished) {
                LockSupport.parkNanos(this, WAIT_INTERVAL_NANOS);
            }
        }
        finally {
            sleepers.remove(current);
            idle.decrementAndGet();
        }
    }

    /**
     * Does a batch of shared work in a helper with the work it makes; a failure stops the copy and goes to the thread
     * which clones.
     */
    // the boundary of the work of a helper: whatever fails, the thread which clones throws it
    @SuppressWarnings("checkstyle:IllegalCatch")
    private void doShared(Object[] batch, LocalWork local) {
        try {
            take(batch, local);
            drain(local);
        }
        catch (Throwable e) {
            local.clear();
            helperFailure.compareAndSet(null, host.toThrow(e));
            // no work starts, the waits for other threads end: also a wait for a slot left busy when the stack
            // overflowed again while it unwound
            stop();
            wake(waiter);
        }
        finally {
            if (outstanding.decrementAndGet() == 0) {
                wake(waiter);
            }
        }
    }

    /**
     * Takes a shared batch into the queue of the current thread, the oldest work last.
     */
    private static void take(Object[] batch, LocalWork local) {
        for (Object work : batch) {
            local.addFirst(work);
        }
    }

    /**
     * Does the work of the queue of the current thread, newest first, with the work it makes.
     */
    @HotPath
    private void drain(LocalWork local) throws Exception {
        for (Object work; active && (work = local.pollFirst()) != null; ) {
            offerWork(local);
            run(work);
        }
    }

    /**
     * Does the work of the queue of the thread which clones, which stops when the thread is interrupted.
     *
     * @throws InterruptedException if the thread is interrupted, the interrupt flag is kept
     */
    @HotPath
    private void drainInterruptibly(LocalWork local, Thread current) throws Exception {
        for (Object work; active && (work = local.pollFirst()) != null; ) {
            if (current.isInterrupted()) {
                throw new InterruptedException();
            }
            offerWork(local);
            run(work);
        }
    }

    /**
     * Runs the second phase of an object or a task.
     */
    @HotPath
    private void run(Object work) throws Exception {
        if (work instanceof CloneSlot) {
            host.runSecondPhase((CloneSlot) work);
        }
        else {
            ((Callable<?>) work).call();
        }
    }

    /**
     * Learns of a failure of a copy.
     *
     * @param failure failure
     */
    void failure(CopyFailure failure) {
        if (!failure.isDependency()) {
            firstFailure.compareAndSet(null, failure);
        }
    }

    /**
     * Does the work of the thread which clones and the shared work, and waits for the work of the helpers, also the
     * work made while waiting.
     *
     * @param local the queue of the current thread
     * @throws Throwable a failure of the work, or {@link InterruptedException} if the thread is interrupted:
     *     {@link #failureOfClone(Throwable)} makes of it what {@code clone()} throws
     */
    void awaitAll(LocalWork local) throws Throwable {
        Thread current = Thread.currentThread();
        drainInterruptibly(local, current);
        do {
            doSharedInterruptibly(local, current);
        }
        while (!helpersDone(current));
    }

    /**
     * Does the shared work in the thread which clones.
     */
    private void doSharedInterruptibly(LocalWork local, Thread current) throws Exception {
        for (Object[] batch; active && (batch = shared.poll()) != null; ) {
            try {
                take(batch, local);
                drainInterruptibly(local, current);
            }
            finally {
                outstanding.decrementAndGet();
            }
        }
    }

    /**
     * Waits a while for the helpers unless their work is done.
     *
     * @return {@code true} if the work of the helpers is done
     * @throws Throwable a failure of a helper, or {@link InterruptedException} if the thread is interrupted
     */
    private boolean helpersDone(Thread current) throws Throwable {
        Throwable failure = helperFailure.get();
        if (failure != null) {
            throw failure;
        }
        if (outstanding.get() == 0) {
            return true;
        }
        waiter = current;
        if (shared.isEmpty() && outstanding.get() != 0 && helperFailure.get() == null) {
            LockSupport.parkNanos(this, WAIT_INTERVAL_NANOS);
        }
        waiter = null;
        if (Thread.interrupted()) {
            current.interrupt();
            throw new InterruptedException();
        }
        return false;
    }

    /**
     * Ends the copy: the helpers leave.
     */
    void finish() {
        finished = true;
        wakeSleepers();
        // a helper which the executor has not started yet must not keep the copy
        submitted.forEach(ParallelHelper::drop);
        submitted.clear();
    }

    private void wakeSleepers() {
        for (Thread thread : sleepers) {
            LockSupport.unpark(thread);
        }
    }

    /**
     * Stops the copy after a failure in the thread which called {@code clone()}, in its own copying or while it
     * waited for the helpers, and returns what {@code clone()} throws: the first failure of a copier instead of a
     * failure which only followed from it in another thread, after the running helpers have ended; for an interrupt
     * of this thread, which the code that waited has set again, a {@link ClonerException} at once. The clone is
     * incomplete: it is not returned.
     *
     * @param e failure
     * @return failure to throw
     */
    Throwable failureOfClone(Throwable e) {
        stop();
        // an interrupt of a thread of the executor is a failure of its work, not an interrupt of clone()
        if (Thread.currentThread().isInterrupted() && isCausedBy(e, InterruptedException.class)) {
            return new ClonerException("Interrupted while waiting for the copying threads.", e);
        }
        awaitStopped();
        CopyFailure first = firstFailure.get();
        // a failure of a helper which is not one of a copier, e.g. a task
        Throwable cause = first != null ? first.toThrow() : helperFailure.get();
        // only says that an object which it needed has failed in another place
        return cause != null && isCausedBy(e, AbstractCopyContext.DependencyFailedException.class) ? cause : e;
    }

    /**
     * Tells whether the failure or a cause of it is of the type: a copier may wrap what the context throws.
     */
    private static boolean isCausedBy(Throwable e, Class<? extends Throwable> type) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Stops the copy: no work starts, the shared work is dropped, the helpers without work leave.
     */
    private void stop() {
        active = false;
        shared.clear();
        wakeSleepers();
    }

    /**
     * Waits until no helper runs. They end soon: no work starts, and their waits for the objects of other threads end
     * when the copy stops; a running copier finishes its object.
     */
    private void awaitStopped() {
        while (running.sum() != 0) {
            LockSupport.parkNanos(STOPPED_CHECK_INTERVAL_NANOS);
        }
    }

}
