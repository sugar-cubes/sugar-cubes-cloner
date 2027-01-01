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

import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ThreadWaitsTest {

    /**
     * Two threads, each busy with the slot which the other one starts to wait for at the same time: if neither found the
     * cycle, both would wait until they look again.
     */
    @Test
    void oneOfTheThreadsWhichWaitForEachOtherFindsTheCycle() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            CyclicBarrier start = new CyclicBarrier(2);
            for (int round = 0; round < 20_000; round++) {
                ThreadWaits waits = new ThreadWaits();
                CloneSlot first = new ConcurrentCloneSlot(new Object());
                CloneSlot second = new ConcurrentCloneSlot(new Object());
                Future<Boolean> one = executor.submit(() -> findsCycle(waits, start, first, second));
                Future<Boolean> other = executor.submit(() -> findsCycle(waits, start, second, first));

                Assertions.assertTrue(one.get() | other.get(), "no thread has found the cycle, round " + round);
            }
        }
        finally {
            executor.shutdownNow();
        }
    }

    private static boolean findsCycle(ThreadWaits waits, CyclicBarrier start, CloneSlot mine, CloneSlot awaited)
        throws Exception {
        start.await();
        Assertions.assertTrue(mine.start());
        waits.start(awaited);
        return waits.isCycle(awaited);
    }

}
