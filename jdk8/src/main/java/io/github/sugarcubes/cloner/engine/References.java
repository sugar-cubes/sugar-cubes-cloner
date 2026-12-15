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
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.generation.GeneratedFieldsCopier;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.FieldAdapterFactory;
import io.github.sugarcubes.cloner.util.TypeCache;

/**
 * The objects which an original references, as far as its copier is one of the engine, which a copy context completes
 * before a record reads through them: the components of an object created from values, the elements of an array or
 * of a container which its copier builds again from the elements, the reference fields otherwise, also of a
 * collection copied by its fields (a {@code TreeSet}, a wrapper of {@code Collections}, a collection of the
 * application), whose clone is made of the copies of its inner objects, not of its elements. A collection copied by
 * its fields is not iterated: a collection of a framework may load its elements when it is iterated. An object of a
 * copier of the user, or one which copies itself ({@link io.github.sugarcubes.cloner.Copyable}), is walked by its
 * reference fields too: its copier asks the context for the copies of the objects it holds, and an object which it
 * does not copy has no clone to complete.
 *
 * @author Maxim Butov
 */
final class References {

    private static final String ENGINE = ObjectCopier.class.getPackage().getName() + ".engine.";

    private static final FieldAdapter[] NO_FIELDS = new FieldAdapter[0];

    private final FieldAdapterFactory adapters;

    /**
     * Adapters of the reference fields of a class and its superclasses which the toolset can read.
     */
    private final TypeCache<FieldAdapter[]> fields;

    /**
     * Creates the references.
     *
     * @param adapters field adapters of the toolset
     * @param caches where the adapters of the fields are cached
     */
    References(FieldAdapterFactory adapters, TypeCache.Kind caches) {
        this.adapters = adapters;
        this.fields = caches.create(this::referenceFields);
    }

    /**
     * Passes the objects which the original references to the action.
     *
     * @param original original object
     * @param copier copier of the original
     * @param action action
     * @throws Exception if a field cannot be read
     */
    @SuppressWarnings("unchecked")
    void forEach(Object original, ObjectCopier<?> copier, Consumer<Object> action) throws Exception {
        ObjectCopier<?> chosen = ChoosingCopier.chooseFor(original, copier);
        if (!isOfEngine(chosen)) {
            if (!original.getClass().isArray()) {
                forEachField(original, action);
            }
            return;
        }
        if (chosen instanceof ValuesCopier) {
            forEachOf(((ValuesCopier<Object>) chosen).model.read(original), action);
        }
        else if (original instanceof Object[]) {
            forEachOf((Object[]) original, action);
        }
        else if (chosen instanceof ContainerCopier) {
            forEachOf(((ContainerCopier<Object>) chosen).elements(original), action);
        }
        else if (chosen instanceof HashContainerCopier) {
            // built again from the elements, or copied by the fields when the hash codes of the keys are not known
            // at once: the objects of the other way have no clones and are skipped
            forEachOf(((HashContainerCopier<Object>) chosen).elementsIfRebuildable(original), action);
            forEachField(original, action);
        }
        else if (!original.getClass().isArray()) {
            forEachField(original, action);
        }
    }

    private void forEachField(Object original, Consumer<Object> action) throws Exception {
        for (FieldAdapter field : fields.get(original.getClass())) {
            action.accept(field.getObject(original));
        }
    }

    private static void forEachOf(Object[] values, Consumer<Object> action) {
        for (Object value : values) {
            action.accept(value);
        }
    }

    private static boolean isOfEngine(ObjectCopier<?> copier) {
        return copier != ObjectCopier.COPYABLE
            && (copier instanceof GeneratedFieldsCopier || copier.getClass().getName().startsWith(ENGINE));
    }

    private FieldAdapter[] referenceFields(Class<?> type) {
        List<FieldAdapter> result = new ArrayList<>();
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) && !field.getType().isPrimitive()) {
                    adapters.newAdapter(field).ifPresent(result::add);
                }
            }
        }
        return result.isEmpty() ? NO_FIELDS : result.toArray(NO_FIELDS);
    }

}
