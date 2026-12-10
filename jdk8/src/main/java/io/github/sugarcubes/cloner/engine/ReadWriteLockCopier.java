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

import java.util.concurrent.locks.ReentrantReadWriteLock;

import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;
import io.github.sugarcubes.cloner.UncopyableObjectException;

/**
 * Copier of a {@code ReentrantReadWriteLock} by its fields: a free lock gets a free clone with the same fairness and
 * its own read hold counts. A lock held by a thread cannot be copied, as a {@code ReentrantLock} whose owner is a
 * thread: the holds of the clone would belong to nobody, and a read hold of the original has no thread in its fields.
 *
 * @param <T> type of the lock
 * @author Maxim Butov
 */
final class ReadWriteLockCopier<T> extends TwoPhaseObjectCopier<T> {

    private final TwoPhaseObjectCopier<T> copier;

    /**
     * Creates the copier.
     *
     * @param copier copier of the lock by its fields
     */
    ReadWriteLockCopier(TwoPhaseObjectCopier<T> copier) {
        this.copier = copier;
    }

    @Override
    public T allocate(T original) throws Exception {
        ReentrantReadWriteLock lock = (ReentrantReadWriteLock) original;
        if (lock.isWriteLocked() || lock.getReadLockCount() != 0) {
            throw new UncopyableObjectException(original.getClass(), "the lock is held by a thread", null);
        }
        return copier.allocate(original);
    }

    @Override
    public void deepCopy(T original, T clone, CopyContext context) throws Exception {
        copier.deepCopy(original, clone, context);
    }

}
