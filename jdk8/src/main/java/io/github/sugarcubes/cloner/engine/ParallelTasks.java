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
     * @throws Throwable the first failure, or {@link ClonerException} if the waiting thread is interrupted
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
                // the clone is incomplete: fail instead of returning it
                cancel();
                Thread.currentThread().interrupt();
                throw new ClonerException("Interrupted while waiting for the copying threads.", e);
            }
            catch (ExecutionException e) {
                cancel();
                Throwable cause = firstFailure.get();
                throw cause != null ? cause : e.getCause();
            }
        }
    }

    private void cancel() {
        running = false;
        Queue<Future<?>> futures = this.futures;
        for (Future<?> future; (future = futures.poll()) != null; ) {
            future.cancel(false);
        }
    }

}
