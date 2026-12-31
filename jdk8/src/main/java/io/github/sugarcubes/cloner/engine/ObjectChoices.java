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

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * What makes a provider choose the copier per object instead of per type: an object policy, which decides for every
 * object, and the predefined clones of objects which their types would share or clear. A setting of an object has
 * priority over the setting of its type, so the objects of such a type are looked up one by one.
 *
 * @author Maxim Butov
 */
final class ObjectChoices {

    /**
     * Copier of an object with a predefined clone or one which is copied already: only tells the context that the object
     * is not shared; the context finds the slot of the object and does not call the copier.
     */
    static final ObjectCopier<Object> PREDEFINED = (original, context) -> {
        throw Checks.mustNotHappen();
    };

    private final boolean objectPolicy;

    private final IdentityHashMap<Object, Object> predefined = new IdentityHashMap<>();

    private final Set<Class<?>> predefinedTypes = new HashSet<>();

    /**
     * Creates the choices.
     *
     * @param objectPolicy whether an object policy decides for every object
     * @param predefined originals whose predefined clones have priority over their types, may be empty
     */
    ObjectChoices(boolean objectPolicy, Collection<Object> predefined) {
        this.objectPolicy = objectPolicy;
        for (Object original : predefined) {
            this.predefined.put(original, original);
            this.predefinedTypes.add(original.getClass());
        }
    }

    /**
     * Tells whether some objects have predefined clones which have priority over their types.
     *
     * @return {@code true} if {@link #isPredefined(Object)} may return {@code true}
     */
    boolean hasPredefined() {
        return !predefined.isEmpty();
    }

    /**
     * Tells whether the object has a predefined clone which has priority over its type.
     *
     * @param original object
     * @return {@code true} if the context must look for the clone of the object
     */
    @HotPath("every object of a cloner with such predefined clones")
    boolean isPredefined(Object original) {
        return predefined.containsKey(original);
    }

    /**
     * Tells whether the copier of an object of the type is chosen per object: never for the constants of enums.
     *
     * @param type type
     * @return {@code true} if the type has no copier of all its objects
     */
    boolean appliesTo(Class<?> type) {
        return (objectPolicy && !EnumSettings.isEnum(type)) || predefinedTypes.contains(type);
    }

    /**
     * Returns the originals whose predefined clones would never be asked for: the provider shares or clears them by
     * their types, their copiers or the object policy, or it has no copier for them, e.g. the toolset cannot read
     * their fields. An object which is shared and is its own clone is not among them, nor is an object of a type which
     * is not copied: the context looks for its clone before it refuses, see {@link UncopyableCopier}.
     *
     * @param provider provider of copiers without predefined clones
     * @param clones predefined clones by their originals
     * @return originals whose clones have priority over their types
     */
    static List<Object> overridden(CopierProvider provider, Map<Object, Object> clones) {
        List<Object> result = new ArrayList<>();
        clones.forEach((original, clone) -> {
            if (isOverridden(provider, original, clone)) {
                result.add(original);
            }
        });
        return result;
    }

    private static boolean isOverridden(CopierProvider provider, Object original, Object clone) {
        try {
            ObjectCopier<?> copier = provider.getCopier(original);
            return copier == ObjectCopier.NULL || (copier == ObjectCopier.NOOP && clone != original);
        }
        catch (ClonerException e) {
            return true;
        }
    }

}
