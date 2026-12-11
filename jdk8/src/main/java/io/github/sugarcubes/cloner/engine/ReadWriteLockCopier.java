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
import io.github.sugarcubes.cloner.spi.FieldAdapter;

/**
 * Copier of the synchronizer of a {@code ReentrantReadWriteLock} by its fields: a free lock gets a free clone with
 * the same fairness and its own read hold counts. A lock held by a thread cannot be copied, as a
 * {@code ReentrantLock} whose owner is a thread: the holds of the clone would belong to nobody, and a read hold of the
 * original has no thread in its fields. The lock and its two views, which an object may keep without the lock, all
 * refer to the synchronizer, so the check is here.
 *
 * @param <T> type of the synchronizer
 * @author Maxim Butov
 */
final class ReadWriteLockCopier<T> extends TwoPhaseObjectCopier<T> {

    /**
     * Name of the class of the synchronizers.
     */
    static final String SYNCHRONIZER = "java.util.concurrent.locks.ReentrantReadWriteLock$Sync";

    private final TwoPhaseObjectCopier<T> copier;

    /**
     * The field of the synchronizer with the numbers of the read and write holds.
     */
    private final FieldAdapter state;

    /**
     * Tells whether the field is a {@code long}, as since JDK 25, not an {@code int}.
     */
    private final boolean wide;

    /**
     * Creates the copier.
     *
     * @param copier copier of the synchronizer by its fields
     * @param state adapter of the field {@code state} of the superclass of the synchronizer
     * @param wide tells whether the field is a {@code long}
     */
    ReadWriteLockCopier(TwoPhaseObjectCopier<T> copier, FieldAdapter state, boolean wide) {
        this.copier = copier;
        this.state = state;
        this.wide = wide;
    }

    @Override
    public T allocate(T original) throws Exception {
        if ((wide ? state.getLong(original) : state.getInt(original)) != 0) {
            throw new UncopyableObjectException(ReentrantReadWriteLock.class, "the lock is held by a thread", null);
        }
        return copier.allocate(original);
    }

    @Override
    public void deepCopy(T original, T clone, CopyContext context) throws Exception {
        copier.deepCopy(original, clone, context);
    }

}
