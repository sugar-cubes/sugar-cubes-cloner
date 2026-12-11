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

import java.lang.reflect.Field;
import java.util.Optional;
import java.util.concurrent.locks.AbstractQueuedSynchronizer;

import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.Toolset;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;
import io.github.sugarcubes.cloner.platform.JdkPlatform;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.util.ClassUtils;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;

/**
 * Copiers of the JDK types whose state is not all in their fields: the clone of a throwable whose stack trace may be
 * hidden from reflection gets it explicitly, a read-write lock is checked not to be held.
 *
 * @author Maxim Butov
 */
final class JdkStateCopiers {

    private JdkStateCopiers() {
    }

    /**
     * Returns the copier which copies the fields of the type by the given one and deals with the rest of the state.
     *
     * @param type type
     * @param copier copier of the type by its model
     * @param toolset low-level tools
     * @return the copier itself for a type without such state
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static ObjectCopier<?> of(Class<?> type, ObjectCopier<?> copier, Toolset toolset) {
        if (!(copier instanceof TwoPhaseObjectCopier)) {
            return copier;
        }
        if (Throwable.class.isAssignableFrom(type) && JdkPlatform.current().lowLevelAccess().hidesStackTraces()) {
            return new StackTraceCopier<>((TwoPhaseObjectCopier) copier);
        }
        if (ClassUtils.isSubtype(type, ReadWriteLockCopier.SYNCHRONIZER)) {
            Field state = ClonerExceptionUtils.replaceException(
                () -> AbstractQueuedSynchronizer.class.getDeclaredField("state"));
            // a toolset which cannot read the field cannot copy the synchronizer either
            Optional<FieldAdapter> adapter = toolset.getFieldAdapterFactory().newAdapter(state);
            if (adapter.isPresent()) {
                return new ReadWriteLockCopier<>((TwoPhaseObjectCopier) copier, adapter.get());
            }
        }
        return copier;
    }

}
