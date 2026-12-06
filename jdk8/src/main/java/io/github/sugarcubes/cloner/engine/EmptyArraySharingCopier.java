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

import java.lang.reflect.Array;

import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Copier of an array type which shares the arrays of no elements: nothing in them can change, and an empty array is
 * often a marker compared by identity. A copy of such a marker breaks the code which checks it, e.g. a throwable whose
 * stack trace is not built yet keeps the empty array {@code UNASSIGNED_STACK}, and its clone with a copy of it had an
 * empty stack trace.
 *
 * @author Maxim Butov
 */
final class EmptyArraySharingCopier extends ChoosingCopier<Object> {

    private final ObjectCopier<?> copier;

    /**
     * Creates the copier.
     *
     * @param copier copier of the arrays with elements
     */
    EmptyArraySharingCopier(ObjectCopier<?> copier) {
        this.copier = copier;
    }

    @HotPath("every copied array")
    @Override
    @SuppressWarnings("unchecked")
    public ObjectCopier<Object> choose(Object original) {
        return (ObjectCopier<Object>) (Array.getLength(original) == 0 ? ObjectCopier.NOOP : copier);
    }

}
