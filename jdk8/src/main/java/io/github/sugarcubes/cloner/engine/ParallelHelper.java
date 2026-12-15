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

/**
 * The task of a helper of a parallel copy given to the executor, see {@link ParallelTasks}. It may wait in the queue
 * of the executor long after the copy has ended, so it references the copy only until then.
 *
 * @author Maxim Butov
 */
final class ParallelHelper implements Runnable {

    private volatile ParallelTasks tasks;

    /**
     * Creates the task.
     *
     * @param tasks the work of the copy
     */
    ParallelHelper(ParallelTasks tasks) {
        this.tasks = tasks;
    }

    @Override
    public void run() {
        ParallelTasks known = tasks;
        if (known != null) {
            known.help();
        }
    }

    /**
     * Drops the copy, which has ended: a task which has not started does nothing.
     */
    void drop() {
        tasks = null;
    }

}
