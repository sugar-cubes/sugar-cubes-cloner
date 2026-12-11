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
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.generation.GeneratedFieldsCopier;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.FieldAdapterFactory;
import io.github.sugarcubes.cloner.util.TypeCache;

/**
 * The objects which an original references, as far as its copier is one of the engine, which a copy context completes
 * before a record reads through them: the components of an object created from values, the elements of an
 * array, a collection or a map, the reference fields otherwise. An object of a copier of the user, or one which copies
 * itself ({@link io.github.sugarcubes.cloner.Copyable}), is not looked into: its copier decides what the clone
 * references, and a collection of a framework may load its elements when it is iterated.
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
        if (!isOfEngine(copier)) {
            return;
        }
        if (copier instanceof ValuesCopier) {
            forEachOf(((ValuesCopier<Object>) copier).model.read(original), action);
        }
        else if (original instanceof Object[]) {
            forEachOf((Object[]) original, action);
        }
        else if (original instanceof Map || original instanceof Collection) {
            forEachElement(original, action);
        }
        else if (!original.getClass().isArray()) {
            for (FieldAdapter field : fields.get(original.getClass())) {
                action.accept(field.getObject(original));
            }
        }
    }

    private static void forEachOf(Object[] values, Consumer<Object> action) {
        for (Object value : values) {
            action.accept(value);
        }
    }

    /**
     * The keys and the values of a map, the elements of a collection.
     */
    private static void forEachElement(Object container, Consumer<Object> action) {
        if (container instanceof Map) {
            ((Map<?, ?>) container).forEach((key, value) -> {
                action.accept(key);
                action.accept(value);
            });
        }
        else {
            ((Collection<?>) container).forEach(action);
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
