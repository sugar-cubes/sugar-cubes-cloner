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

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReferenceFieldUpdater;
import java.util.function.Supplier;

/**
 * A reference set once by a value computed once: concurrent threads which need the value while one thread computes it
 * wait for it instead of computing it again.
 *
 * <ul>
 *     <li>The state is {@code null}, a mark of the computation (the thread and a latch) or the value; reading the value
 *     costs a volatile read and a type check.</li>
 *     <li>A failed computation leaves no value: its thread gets the exception, the waiting threads compute again, one
 *     of them at a time, so a value which cannot be computed fails in every call, as without the reference.</li>
 *     <li>A computation which needs the value of the same reference in the same thread fails with
 *     {@link IllegalStateException}: it would wait for itself. Computations which need the values of other references
 *     must not depend on each other in a cycle, threads computing them would wait for each other.</li>
 *     <li>Waiting is not interrupted: the interrupt status of the thread is restored when the value is known.</li>
 * </ul>
 *
 * @param <V> type of the value
 * @author Maxim Butov
 */
public final class OnceReference<V> {

    @SuppressWarnings("rawtypes")
    private static final AtomicReferenceFieldUpdater<OnceReference, Object> STATE =
        AtomicReferenceFieldUpdater.newUpdater(OnceReference.class, Object.class, "state");

    /**
     * Mark of a computation in progress.
     */
    private static final class Computation {

        final Thread thread = Thread.currentThread();

        final CountDownLatch done = new CountDownLatch(1);

        /**
         * Waits for the end of the computation, successful or not.
         */
        void await() {
            boolean interrupted = false;
            while (true) {
                try {
                    done.await();
                    break;
                }
                catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }

    }

    /**
     * {@code null}, a {@link Computation} or the value.
     */
    private volatile Object state;

    /**
     * Returns the value, computes it if there is none: in this thread, or waits for the thread which computes it.
     *
     * @param supplier computes the value, not {@code null}
     * @return value
     * @throws IllegalStateException if the computation needs the value itself or computes {@code null}
     */
    @SuppressWarnings("unchecked")
    public V get(Supplier<? extends V> supplier) {
        while (true) {
            Object current = state;
            if (current == null) {
                Computation computation = new Computation();
                if (STATE.compareAndSet(this, null, computation)) {
                    return compute(supplier, computation);
                }
            }
            else if (current instanceof Computation) {
                Computation computation = (Computation) current;
                if (computation.thread == Thread.currentThread()) {
                    throw new IllegalStateException("The value is needed by its own computation.");
                }
                computation.await();
            }
            else {
                return (V) current;
            }
        }
    }

    private V compute(Supplier<? extends V> supplier, Computation computation) {
        try {
            V value = supplier.get();
            if (value == null) {
                throw new IllegalStateException("The computed value is null.");
            }
            state = value;
            return value;
        }
        finally {
            // a failed computation leaves no value, the waiting threads compute again
            STATE.compareAndSet(this, computation, null);
            computation.done.countDown();
        }
    }

    /**
     * Returns the value if it is computed.
     *
     * @return value, or {@code null} if there is none yet or it is being computed
     */
    @SuppressWarnings("unchecked")
    public V getIfPresent() {
        Object current = state;
        return current instanceof Computation ? null : (V) current;
    }

    /**
     * Sets the value if there is none and nobody computes it.
     *
     * @param value value, not {@code null}
     * @return {@code true} if the value is set
     */
    public boolean setIfAbsent(V value) {
        Checks.argNotNull(value, "Value");
        return STATE.compareAndSet(this, null, value);
    }

}
