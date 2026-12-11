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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;

import io.github.sugarcubes.cloner.spi.FieldAdapterFactory;
import io.github.sugarcubes.cloner.util.ClassUtils;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;
import io.github.sugarcubes.cloner.util.TypeCache;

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
 * the class and of its superclasses. The classes of the JDK are no exception: their sentinels
 * ({@code TreeSet.PRESENT}, {@code EnumMap.NULL}) and canonical instances ({@code Proxy.NO_PROXY}) are compared by
 * identity. For a class of the JDK the constants of the classes it is nested in are taken too: a nested class of the
 * JDK uses the private constants of its outer class, e.g. the sentinel of {@code ImmutableCollections} in
 * {@code Set.of(x)}. Not for other classes: an outer class would be initialized by the copying of an object which
 * does not need it, and all its constants would be registered for every such object.</p>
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
    private final TypeCache<Object[]> declared;

    /**
     * Constants of types: of the class and its superclasses.
     */
    private final TypeCache<Object[]> constants;

    /**
     * Constants of the classes of the JDK among the class and its superclasses.
     */
    private final TypeCache<Object[]> jdkConstants;

    /**
     * Creates the constants.
     *
     * @param adapters field adapters of the toolset
     * @param generated values of the static fields of a class read by its generated copier, if the class has one
     * @param excluded values which are not constants: shared anyway or copied as the configuration says
     * @param caches where the constants are cached
     */
    ClassConstants(FieldAdapterFactory adapters, Function<Class<?>, Optional<Object[]>> generated,
        Predicate<Object> excluded, TypeCache.Kind caches) {
        this.adapters = adapters;
        this.generated = generated;
        this.excluded = excluded;
        this.declared = caches.create(this::declaredBy);
        this.constants = caches.create(type -> collect(type, false));
        this.jdkConstants = caches.create(type -> collect(type, true));
    }

    /**
     * Returns the constants of the type: of the class and its superclasses, for the classes of the JDK among them
     * also of the classes they are nested in.
     *
     * @param type type
     * @return constants, {@link #NONE} if none
     */
    Object[] of(Class<?> type) {
        return constants.get(type);
    }

    /**
     * Returns the constants which the classes of the JDK among the class and its superclasses declare, with the
     * classes they are nested in: the JDK compares them by identity, so they are shared whatever the configuration
     * says about the constants of classes.
     *
     * @param type type
     * @return constants, {@link #NONE} if none
     */
    Object[] ofJdk(Class<?> type) {
        return jdkConstants.get(type);
    }

    /**
     * Returns the constants of a class named by the configuration, as {@link #of(Class)}.
     *
     * @param type class
     * @return constants
     */
    Object[] ofNamed(Class<?> type) {
        return collect(type, false);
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

    private Object[] collect(Class<?> type, boolean jdkOnly) {
        Values result = new Values();
        Set<Class<?>> classes = new HashSet<>();
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            boolean jdk = ClassUtils.isJdkClass(current);
            if (jdkOnly && !jdk) {
                continue;
            }
            // the classes a class of the JDK is nested in; the outer classes of other classes are left alone
            for (Class<?> outer = current; outer != null && classes.add(outer);
                outer = jdk ? outer.getEnclosingClass() : null) {
                result.addAll(declared.get(outer));
                // also for a nested class: an entry of the map may be reached before the map
                Class<?> kept = keepsConstantsOf(outer);
                if (kept != null && classes.add(kept)) {
                    result.addAll(declared.get(kept));
                }
            }
        }
        return result.toArray();
    }

    /**
     * Returns the class of the JDK whose constant the objects of the given class keep: a set keeps its marker of a
     * present element as the values of its map, which may be reached before the set, e.g. through an iterator of the
     * set.
     *
     * @param type class
     * @return class whose constants are met in the objects of the class, or {@code null}
     */
    private static Class<?> keepsConstantsOf(Class<?> type) {
        if (type == HashMap.class) {
            return HashSet.class;
        }
        return type == TreeMap.class ? TreeSet.class : null;
    }

    private Object[] declaredBy(Class<?> type) {
        Object[] values = generated.apply(type).orElseGet(() -> readDeclared(type));
        Values result = new Values();
        for (Object value : values) {
            add(value, result);
        }
        return result.toArray();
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
    private void add(Object value, Values result) {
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
    private void addCollection(Object collection, Values result) {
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

    /**
     * Distinct objects in the order of addition. Not a set of an {@code IdentityHashMap}: it gives its own sentinel
     * {@code IdentityHashMap.NULL_KEY}, a constant of the JDK itself, back as {@code null}.
     */
    private static final class Values {

        private final List<Object> ordered = new ArrayList<>();

        private final Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());

        boolean contains(Object value) {
            return seen.contains(value);
        }

        void add(Object value) {
            if (seen.add(value)) {
                ordered.add(value);
            }
        }

        void addAll(Object[] values) {
            for (Object value : values) {
                add(value);
            }
        }

        Object[] toArray() {
            return ordered.isEmpty() ? NONE : ordered.toArray();
        }

    }

}
