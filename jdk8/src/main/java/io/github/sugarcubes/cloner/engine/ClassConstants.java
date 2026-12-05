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
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import io.github.sugarcubes.cloner.spi.FieldAdapterFactory;
import io.github.sugarcubes.cloner.util.ClassUtils;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;

/**
 * Constants of classes, which clones share: the values of the {@code static final} reference fields declared by a
 * class, see {@link ClassUtils#isStaticReference(Field)}, without the values which are shared anyway or copied as the
 * configuration says, and without collections which may change.
 *
 * <ul>
 *     <li>A non-empty array is a constant, and so are the constants among its elements (a table of constants).</li>
 *     <li>An immutable collection of the JDK ({@code List.of()}, {@code Set.of()}, {@code Map.of()}) is a constant,
 *     and so are the constants among its elements, keys and values.</li>
 *     <li>An unmodifiable view ({@code Collections.unmodifiableList()} and others) is a constant, its elements are
 *     not: the collection behind it may change.</li>
 *     <li>Other collections and maps are not constants: they are caches and registries, which change.</li>
 * </ul>
 *
 * <p>The values are those of the generated copier of the class, which reads them directly, or else read by the field
 * adapters of the toolset; a field the toolset cannot read is skipped. The constants of a type are the constants of
 * the class and of its superclasses up to the first class of the JDK: the constants of the JDK compared by identity
 * are known to the platform, reading the fields of the JDK would open its packages.</p>
 *
 * @author Maxim Butov
 */
final class ClassConstants {

    /**
     * No constants.
     */
    static final Object[] NONE = new Object[0];

    private static final String IMMUTABLE_COLLECTIONS = "java.util.ImmutableCollections$";

    private static final String UNMODIFIABLE_VIEWS = "java.util.Collections$Unmodifiable";

    private final FieldAdapterFactory adapters;

    private final Function<Class<?>, Optional<Object[]>> generated;

    private final Predicate<Object> excluded;

    /**
     * Constants declared by classes.
     */
    private final ClassValue<Object[]> declared = new ClassValue<Object[]>() {
        @Override
        protected Object[] computeValue(Class<?> type) {
            return declaredBy(type);
        }
    };

    /**
     * Constants of types: of the class and its superclasses.
     */
    private final ClassValue<Object[]> constants = new ClassValue<Object[]>() {
        @Override
        protected Object[] computeValue(Class<?> type) {
            return ClassUtils.isJdkClass(type) ? NONE : collect(type);
        }
    };

    /**
     * Creates the constants.
     *
     * @param adapters field adapters of the toolset
     * @param generated values of the static fields of a class read by its generated copier, if the class has one
     * @param excluded values which are not constants: shared anyway or copied as the configuration says
     */
    ClassConstants(FieldAdapterFactory adapters, Function<Class<?>, Optional<Object[]>> generated,
        Predicate<Object> excluded) {
        this.adapters = adapters;
        this.generated = generated;
        this.excluded = excluded;
    }

    /**
     * Returns the constants of the type: of the class and its superclasses, not of the JDK.
     *
     * @param type type
     * @return constants, {@link #NONE} if none
     */
    Object[] of(Class<?> type) {
        return constants.get(type);
    }

    /**
     * Returns the constants of a class named by the configuration: of the class, even of the JDK, and of its
     * superclasses, not of the JDK.
     *
     * @param type class
     * @return constants
     */
    Object[] ofNamed(Class<?> type) {
        return collect(type);
    }

    /**
     * Reads a static field by the field adapters of the toolset.
     *
     * @param field static field
     * @return value, empty if it is {@code null} or the toolset cannot read the field
     */
    private Optional<Object> read(Field field) {
        return adapters.newAdapter(field).map(adapter -> ClonerExceptionUtils.replaceException(() -> adapter.getObject(null)));
    }

    private Object[] collect(Class<?> type) {
        Set<Object> result = Collections.newSetFromMap(new IdentityHashMap<>());
        Collections.addAll(result, declared.get(type));
        for (Class<?> current = type.getSuperclass(); current != null && !ClassUtils.isJdkClass(current);
            current = current.getSuperclass()) {
            Collections.addAll(result, declared.get(current));
        }
        return result.isEmpty() ? NONE : result.toArray();
    }

    private Object[] declaredBy(Class<?> type) {
        Object[] values = generated.apply(type).orElseGet(() -> readDeclared(type));
        Set<Object> result = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Object value : values) {
            add(value, result);
        }
        return result.isEmpty() ? NONE : result.toArray();
    }

    private Object[] readDeclared(Class<?> type) {
        ClassUtils.initialize(type);
        return Arrays.stream(type.getDeclaredFields())
            .filter(ClassUtils::isStaticReference)
            .map(this::read)
            .filter(Optional::isPresent)
            .map(Optional::get)
            .toArray();
    }

    /**
     * Adds the value if it is a constant, and the constants among its elements if it is a table of constants.
     */
    private void add(Object value, Set<Object> result) {
        if (value == null || result.contains(value) || excluded.test(value)) {
            return;
        }
        if (value.getClass().isArray()) {
            result.add(value);
            if (value instanceof Object[]) {
                for (Object element : (Object[]) value) {
                    add(element, result);
                }
            }
        }
        else if (value instanceof Collection || value instanceof Map) {
            addCollection(value, result);
        }
        else {
            result.add(value);
        }
    }

    /**
     * Adds an immutable collection with its elements, an unmodifiable view without them, skips other collections.
     */
    private void addCollection(Object collection, Set<Object> result) {
        String name = collection.getClass().getName();
        if (name.startsWith(IMMUTABLE_COLLECTIONS)) {
            result.add(collection);
            if (collection instanceof Map) {
                ((Map<?, ?>) collection).forEach((key, value) -> {
                    add(key, result);
                    add(value, result);
                });
            }
            else {
                ((Collection<?>) collection).forEach(element -> add(element, result));
            }
        }
        else if (name.startsWith(UNMODIFIABLE_VIEWS)) {
            result.add(collection);
        }
    }

}
