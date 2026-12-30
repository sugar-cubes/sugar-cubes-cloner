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

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.spi.FieldAdapter;

/**
 * Copier provider interface.
 *
 * @author Maxim Butov
 */
public interface CopierProvider {

    /**
     * Returns copier for the object.
     *
     * @param <T> object type
     * @param original original object
     * @return copier, not a {@link ChoosingCopier}
     */
    default <T> ObjectCopier<T> getCopier(T original) {
        return ChoosingCopier.chooseFor(original, findCopier(original));
    }

    /**
     * Returns copier for the object, or the {@link ChoosingCopier} of its type, which has not chosen yet.
     *
     * @param <T> object type
     * @param original original object
     * @return copier
     */
    <T> ObjectCopier<T> findCopier(T original);

    /**
     * Returns the copier of every object of the type, which a copy context may keep for the type: {@code null} if the
     * copier is chosen per object (an object policy). A {@link ChoosingCopier} chooses per object itself.
     *
     * @param type type of an object being copied
     * @return copier or {@code null}
     */
    default ObjectCopier<?> typeCopier(Class<?> type) {
        return null;
    }

    /**
     * Returns the constants of the type which clones share: a copy context registers them as singletons before it
     * copies the first object of the type.
     *
     * @param type type of an object being copied
     * @return constants, empty array if none
     */
    default Object[] constantsOf(Class<?> type) {
        return ClassConstants.NONE;
    }

    /**
     * Tells whether the provider keeps the constants of the type which {@link #constantsOf(Class)} has given: they
     * will not change, a copy context may keep them too. The provider does not keep the constants read while the
     * current thread runs a static initializer: the class it initializes may set more of them.
     *
     * @param type type of an object being copied
     * @return {@code true} if a copy context may keep the constants for its later copies
     */
    default boolean keepsConstants(Class<?> type) {
        return true;
    }

    /**
     * Returns the adapter of a field, for the holes left by copy constructors.
     *
     * @param declaringClass class declaring the field
     * @param field name of the field
     * @param descriptor descriptor of the type of the field, {@code null} if not known
     * @return field adapter
     * @throws ClonerException if the field cannot be accessed
     */
    default FieldAdapter fieldAdapter(Class<?> declaringClass, String field, String descriptor) {
        throw new ClonerException(String.format("%s does not support copy constructors.", getClass().getName()));
    }

    /**
     * Returns the references of the originals, which a copy context completes before a record reads through them, see
     * {@link References}.
     *
     * @return references, {@code null} if the provider does not know them
     */
    default References references() {
        return null;
    }

}
