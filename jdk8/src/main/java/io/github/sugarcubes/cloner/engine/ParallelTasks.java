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

import java.util.Queue;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.LockSupport;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Tasks of a parallel copy and the owner of its state: the copy runs until it fails or the thread which clones is
 * interrupted. Then it stops: no task starts, the waits of the running tasks for objects of other threads end, and
 * after a failure {@code clone()} waits for the running tasks before it throws, so nothing copies in the background
 * afterwards. After an interrupt it throws at once, as the interrupt asks: a running task ends with the object it
 * copies. The copy throws the first failure which is a cause, not a failure because of another one.
 *
 * @author Maxim Butov
 */
final class ParallelTasks {

    /**
     * The second phase of the copy of an object, run by a task.
     */
    @FunctionalInterface
    interface SecondPhase {

        /**
         * Runs the second phase.
         *
         * @param slot slot of the object
         * @return anything
         * @throws Exception a failure of a copier
         */
        Object run(CloneSlot slot) throws Exception;

    }

    /**
     * How often the thread which clones looks whether the running tasks have ended, after a failure.
     */
    private static final long STOPPED_CHECK_INTERVAL_NANOS = 1_000_000;

    private final ExecutorService executor;

    private final SecondPhase secondPhase;

    /**
     * Run by the thread of the executor after every task.
     */
    private final Runnable endOfTask;

    /**
     * Tasks which are running: counted when they start and when they end, also those which start after the copy has
     * stopped and do nothing.
     */
    private final LongAdder running = new LongAdder();

    private final Queue<Future<?>> futures = new ConcurrentLinkedDeque<>();

    /**
     * Cleared when the copy fails or is interrupted: no task is submitted or starts, the waits of the tasks end.
     */
    private volatile boolean active = true;

    /**
     * The first failure which is a cause: the futures report failures in their order, a copy waiting for a failed
     * object may come first.
     */
    private final AtomicReference<Throwable> firstFailure = new AtomicReference<>();

    /**
     * Creates the tasks of a copy.
     *
     * @param executor executor of the tasks
     * @param secondPhase the second phase of an object, which the context runs
     * @param endOfTask run by the thread of the executor after every task
     */
    ParallelTasks(ExecutorService executor, SecondPhase secondPhase, Runnable endOfTask) {
        this.executor = executor;
        this.secondPhase = secondPhase;
        this.endOfTask = endOfTask;
    }

    /**
     * Submits the second phase of an object unless the copy has stopped.
     *
     * @param slot slot of the object
     */
    @HotPath
    void submitSecondPhase(CloneSlot slot) {
        if (active) {
            futures.offer(executor.submit(() -> run(slot, null)));
        }
    }

    /**
     * Submits a task of a copier unless the copy has stopped.
     *
     * @param task task
     */
    void submit(Callable<?> task) {
        if (active) {
            futures.offer(executor.submit(() -> run(null, task)));
        }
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
     * Runs the second phase of the object or the task, unless the copy has stopped: counted as running before the
     * state is read, so the thread which waits for the running tasks either sees it or it sees the stop.
     */
    @HotPath
    private Object run(CloneSlot slot, Callable<?> task) throws Exception {
        running.increment();
        try {
            if (!active) {
                return null;
            }
            return slot != null ? secondPhase.run(slot) : task.call();
        }
        finally {
            endOfTask.run();
            running.decrement();
        }
    }

    /**
     * Learns of a failure of a copy.
     *
     * @param e failure
     */
    void failure(Throwable e) {
        if (!(e instanceof AbstractCopyContext.DependencyFailedException)) {
            firstFailure.compareAndSet(null, e);
        }
    }

    /**
     * Waits for all tasks, also those submitted while waiting.
     *
     * @throws Throwable a failure of a task, or {@link InterruptedException} if the waiting thread is interrupted:
     *     {@link #failureOfClone(Throwable)} makes of it what {@code clone()} throws
     */
    // the failure of a copier is thrown as it is, not wrapped into ExecutionException
    @SuppressWarnings("PMD.PreserveStackTrace")
    void awaitAll() throws Throwable {
        Queue<Future<?>> futures = this.futures;
        for (Future<?> future; (future = futures.poll()) != null; ) {
            try {
                future.get();
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            }
            catch (ExecutionException e) {
                throw e.getCause();
            }
        }
    }

    /**
     * Stops the copy after a failure in the thread which called {@code clone()}, in its own copying or while it
     * waited for the tasks, and returns what {@code clone()} throws: the first failure of a copier instead of a
     * failure which only followed from it in another thread, after the running tasks have ended; for an interrupt of
     * this thread, which the code that waited has set again, a {@link ClonerException} at once. The clone is
     * incomplete: it is not returned.
     *
     * @param e failure
     * @return failure to throw
     */
    Throwable failureOfClone(Throwable e) {
        stop();
        // an interrupt of a thread of the executor is a failure of its task, not an interrupt of clone()
        if (Thread.currentThread().isInterrupted() && isCausedBy(e, InterruptedException.class)) {
            return new ClonerException("Interrupted while waiting for the copying threads.", e);
        }
        awaitStopped();
        Throwable cause = firstFailure.get();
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
     * Stops the copy: no task is submitted or starts, the queued ones are cancelled.
     */
    private void stop() {
        active = false;
        Queue<Future<?>> futures = this.futures;
        for (Future<?> future; (future = futures.poll()) != null; ) {
            future.cancel(false);
        }
    }

    /**
     * Waits until no task runs. They end soon: none starts, and their waits for the objects of other threads end
     * when the copy stops; a running copier finishes its object.
     */
    private void awaitStopped() {
        while (running.sum() != 0) {
            LockSupport.parkNanos(STOPPED_CHECK_INTERVAL_NANOS);
        }
    }

}
