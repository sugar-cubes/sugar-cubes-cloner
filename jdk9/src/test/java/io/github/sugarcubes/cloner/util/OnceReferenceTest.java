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
package io.github.sugarcubes.cloner.util;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Tests of {@link OnceReference}.
 *
 * @author Maxim Butov
 */
@Timeout(30)
class OnceReferenceTest {

    private static final class Failure extends RuntimeException {

        Failure(String message) {
            super(message);
        }

    }

    @Test
    void valueIsComputedOnceByConcurrentThreads() throws Exception {
        OnceReference<Object> reference = new OnceReference<>();
        AtomicInteger computed = new AtomicInteger();
        int threads = 8;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Object>> values = new ArrayList<>();
            for (int k = 0; k < threads; k++) {
                values.add(executor.submit(() -> {
                    start.await();
                    return reference.get(() -> {
                        computed.incrementAndGet();
                        sleep(100);
                        return new Object();
                    });
                }));
            }
            start.countDown();
            Object value = values.get(0).get();
            for (Future<Object> other : values) {
                Assertions.assertSame(value, other.get());
            }
            Assertions.assertEquals(1, computed.get());
            Assertions.assertSame(value, reference.getIfPresent());
        }
        finally {
            executor.shutdownNow();
        }
    }

    @Test
    void waitingThreadComputesAgainAfterFailure() throws Exception {
        OnceReference<String> reference = new OnceReference<>();
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<String> failing = executor.submit(() -> reference.get(() -> {
                started.countDown();
                await(release);
                throw new Failure("first");
            }));
            started.await();
            Thread[] waiter = new Thread[1];
            Future<String> waiting = executor.submit(() -> {
                waiter[0] = Thread.currentThread();
                return reference.get(() -> "second");
            });
            // the second thread waits for the first one
            while (waiter[0] == null || waiter[0].getState() != Thread.State.WAITING) {
                Thread.sleep(10);
            }
            Assertions.assertNull(reference.getIfPresent());
            Assertions.assertFalse(reference.setIfAbsent("set"));
            release.countDown();

            Exception e = Assertions.assertThrows(Exception.class, failing::get);
            Assertions.assertEquals("first", e.getCause().getMessage());
            Assertions.assertEquals("second", waiting.get());
            Assertions.assertEquals("second", reference.getIfPresent());
        }
        finally {
            executor.shutdownNow();
        }
    }

    @Test
    void failedComputationLeavesNoValue() {
        OnceReference<String> reference = new OnceReference<>();
        Assertions.assertThrows(Failure.class, () -> reference.get(() -> {
            throw new Failure("failed");
        }));
        Assertions.assertNull(reference.getIfPresent());
        Assertions.assertEquals("value", reference.get(() -> "value"));
    }

    @Test
    void computationMustNotNeedItsOwnValue() {
        OnceReference<String> reference = new OnceReference<>();
        Assertions.assertThrows(IllegalStateException.class, () -> reference.get(() -> reference.get(() -> "inner")));
        Assertions.assertEquals("value", reference.get(() -> "value"));
    }

    @Test
    void computedValueMustNotBeNull() {
        OnceReference<String> reference = new OnceReference<>();
        Assertions.assertThrows(IllegalStateException.class, () -> reference.get(() -> null));
        Assertions.assertNull(reference.getIfPresent());
    }

    @Test
    void valueIsSetOnce() {
        OnceReference<String> reference = new OnceReference<>();
        Assertions.assertTrue(reference.setIfAbsent("set"));
        Assertions.assertFalse(reference.setIfAbsent("again"));
        Assertions.assertEquals("set", reference.get(() -> "computed"));
    }

    private static void sleep(long millis) {
        try {
            TimeUnit.MILLISECONDS.sleep(millis);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

}
