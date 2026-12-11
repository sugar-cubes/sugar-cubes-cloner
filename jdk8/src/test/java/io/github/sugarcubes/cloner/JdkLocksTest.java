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
package io.github.sugarcubes.cloner;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Locks of {@code java.util.concurrent}: a free lock gets a free clone of its own, a lock held by a thread is not
 * copied.
 */
class JdkLocksTest {

    /**
     * A lock of an application, with state of its own.
     */
    static final class NamedLock extends ReentrantReadWriteLock {

        final String name;

        NamedLock(String name) {
            super(true);
            this.name = name;
        }

    }

    private static <T> T clone(CloningMode mode, T original) {
        return Cloners.builder().mode(mode).build().clone(original);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void freeReentrantLock(CloningMode mode) {
        ReentrantLock original = new ReentrantLock(true);

        ReentrantLock clone = clone(mode, original);
        clone.lock();

        Assertions.assertTrue(clone.isFair());
        Assertions.assertTrue(clone.isHeldByCurrentThread());
        Assertions.assertFalse(original.isLocked());
        clone.unlock();
    }

    @Test
    void heldReentrantLockIsNotCopied() {
        ReentrantLock original = new ReentrantLock();
        original.lock();
        try {
            Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(original));
        }
        finally {
            original.unlock();
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void freeReadWriteLockHasItsOwnHolds(CloningMode mode) {
        ReentrantReadWriteLock original = new ReentrantReadWriteLock(true);
        // the original has counted the holds of this thread before
        original.readLock().lock();
        original.readLock().unlock();
        original.readLock().lock();
        original.readLock().unlock();

        ReentrantReadWriteLock clone = clone(mode, original);
        clone.readLock().lock();

        Assertions.assertTrue(clone.isFair());
        Assertions.assertEquals(1, clone.getReadHoldCount());
        Assertions.assertEquals(0, original.getReadHoldCount());
        Assertions.assertFalse(clone.writeLock().tryLock());
        clone.readLock().unlock();
        Assertions.assertThrows(IllegalMonitorStateException.class, () -> clone.readLock().unlock());
        Assertions.assertTrue(clone.writeLock().tryLock());
    }

    @Test
    void readWriteLockHeldForReadingIsNotCopied() {
        ReentrantReadWriteLock original = new ReentrantReadWriteLock();
        original.readLock().lock();
        try {
            Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(original));
        }
        finally {
            original.readLock().unlock();
        }
    }

    @Test
    void readWriteLockHeldByAnotherReaderIsNotCopied() throws Exception {
        ReentrantReadWriteLock original = new ReentrantReadWriteLock();
        // this thread reads first and leaves, another thread still reads: the lock has no reader thread in its fields
        original.readLock().lock();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        Thread reader = new Thread(() -> {
            original.readLock().lock();
            locked.countDown();
            try {
                done.await();
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            finally {
                original.readLock().unlock();
            }
        });
        reader.start();
        locked.await();
        original.readLock().unlock();
        try {
            Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(original));
        }
        finally {
            done.countDown();
            reader.join();
        }
    }

    @Test
    void writeLockedReadWriteLockIsNotCopied() {
        ReentrantReadWriteLock original = new ReentrantReadWriteLock();
        original.writeLock().lock();
        try {
            Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(original));
        }
        finally {
            original.writeLock().unlock();
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void subclassOfReadWriteLock(CloningMode mode) {
        NamedLock original = new NamedLock("orders");

        NamedLock clone = clone(mode, original);
        clone.writeLock().lock();

        Assertions.assertEquals("orders", clone.name);
        Assertions.assertTrue(clone.isFair());
        Assertions.assertFalse(original.isWriteLocked());
        clone.writeLock().unlock();
    }

    /**
     * Keeps the two views of a lock, not the lock.
     */
    static final class Guard {

        final Lock read;

        final Lock write;

        Guard(ReentrantReadWriteLock lock) {
            this.read = lock.readLock();
            this.write = lock.writeLock();
        }

    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void viewsOfFreeReadWriteLock(CloningMode mode) {
        Guard original = new Guard(new ReentrantReadWriteLock());

        Guard clone = clone(mode, original);
        clone.read.lock();

        Assertions.assertFalse(clone.write.tryLock());
        Assertions.assertTrue(original.write.tryLock());
        original.write.unlock();
        clone.read.unlock();
        Assertions.assertTrue(clone.write.tryLock());
    }

    @Test
    void viewsOfReadWriteLockHeldByAnotherReaderAreNotCopied() throws Exception {
        Guard original = new Guard(new ReentrantReadWriteLock());
        // this thread reads first and leaves, another thread still reads: the lock has no reader thread in its fields
        original.read.lock();
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(1);
        Thread reader = new Thread(() -> {
            original.read.lock();
            locked.countDown();
            try {
                done.await();
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            finally {
                original.read.unlock();
            }
        });
        reader.start();
        locked.await();
        original.read.unlock();
        try {
            UncopyableObjectException e =
                Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(original));
            Assertions.assertTrue(e.getMessage().contains("the lock is held by a thread"), e.getMessage());
        }
        finally {
            done.countDown();
            reader.join();
        }
    }

}
