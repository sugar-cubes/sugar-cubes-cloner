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

import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Copier which chooses the actual copier for every object, e.g. a single-phase or a two-phase one. The copier provider
 * returns the chosen copier, so this one never copies itself.
 *
 * @param <T> object type
 * @author Maxim Butov
 */
public abstract class ChoosingCopier<T> implements ObjectCopier<T> {

    /**
     * Chooses the copier for the object.
     *
     * @param original original object
     * @return copier of the object
     */
    @HotPath
    public abstract ObjectCopier<T> choose(T original);

    /**
     * Tells whether the choice reads the whole original, e.g. all elements of a collection: a copy context does not ask
     * then for an object which it copies already, a graph may have many references to it.
     *
     * @return {@code true} if the choice takes time
     */
    public boolean readsOriginal() {
        return false;
    }

    /**
     * Returns the copier of the object: the copier chosen for it if the copier of its type chooses, otherwise the
     * copier of the type.
     *
     * @param original original object
     * @param copier copier of the type of the object
     * @param <T> object type
     * @return copier of the object
     */
    @HotPath
    @SuppressWarnings("unchecked")
    public static <T> ObjectCopier<T> chooseFor(T original, ObjectCopier<?> copier) {
        return copier instanceof ChoosingCopier
            ? ((ChoosingCopier<T>) copier).choose(original)
            : (ObjectCopier<T>) copier;
    }

    @Override
    public T copy(T original, CopyContext context) throws Exception {
        throw Checks.mustNotHappen();
    }

}
