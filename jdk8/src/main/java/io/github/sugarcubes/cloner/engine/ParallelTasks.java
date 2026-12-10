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

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Tasks of a parallel copy: submitted to the executor until the copy fails or is interrupted, awaited by the thread
 * which clones. The copy throws the first failure which is a cause, not a failure because of another one.
 *
 * @author Maxim Butov
 */
final class ParallelTasks {

    private final ExecutorService executor;

    private final Queue<Future<?>> futures = new ConcurrentLinkedDeque<>();

    /**
     * Cleared when the copy fails or is interrupted: further tasks are not submitted.
     */
    private volatile boolean running = true;

    /**
     * The first failure which is a cause: the futures report failures in their order, a copy waiting for a failed
     * object may come first.
     */
    private final AtomicReference<Throwable> firstFailure = new AtomicReference<>();

    /**
     * Creates the tasks of a copy.
     *
     * @param executor executor of the tasks
     */
    ParallelTasks(ExecutorService executor) {
        this.executor = executor;
    }

    /**
     * Submits a task unless the copy has failed.
     *
     * @param task task
     */
    @HotPath
    void submit(Callable<?> task) {
        if (running) {
            futures.offer(executor.submit(task));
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
     * failure which only followed from it in another thread; for an interrupt of this thread, which the code that
     * waited has set again, a {@link ClonerException}. The clone is incomplete: it is not returned.
     *
     * @param e failure
     * @return failure to throw
     */
    Throwable failureOfClone(Throwable e) {
        cancel();
        // an interrupt of a thread of the executor is a failure of its task, not an interrupt of clone()
        if (Thread.currentThread().isInterrupted() && isCausedBy(e, InterruptedException.class)) {
            return new ClonerException("Interrupted while waiting for the copying threads.", e);
        }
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

    private void cancel() {
        running = false;
        Queue<Future<?>> futures = this.futures;
        for (Future<?> future; (future = futures.poll()) != null; ) {
            future.cancel(false);
        }
    }

}
