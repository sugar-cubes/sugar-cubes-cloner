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
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;

import io.github.sugarcubes.cloner.spi.FieldAdapterFactory;
import io.github.sugarcubes.cloner.util.HotPath;
import io.github.sugarcubes.cloner.util.TypeCache;

/**
 * Copies the counters of structural modifications ({@code modCount}) of the JDK containers rebuilt by the cloner and
 * of the maps behind sets ({@code HashSet}, {@code TreeSet}). Views and iterators copied with a container
 * ({@code subList()}, an iterator in progress) keep the counter of the original, a rebuilt container counts its own
 * modifications: without the counter of the original they would fail with
 * {@link java.util.ConcurrentModificationException}. A field the toolset cannot access is skipped.
 *
 * @author Maxim Butov
 */
final class ModCounts {

    /**
     * Copies nothing.
     */
    static final ModCounts NONE = new ModCounts(field -> Optional.empty(), TypeCache.Kind.CLASS);

    private static final String MOD_COUNT = "modCount";

    /**
     * Fields of sets which keep their elements in a map.
     */
    private static final Map<Class<?>, String> BACKING_MAPS;

    static {
        Map<Class<?>, String> maps = new HashMap<>();
        maps.put(HashSet.class, "map");
        maps.put(TreeSet.class, "m");
        BACKING_MAPS = Collections.unmodifiableMap(maps);
    }

    /**
     * Copies a counter or a container behind a container.
     */
    @FunctionalInterface
    private interface Step {

        void copy(Object original, Object clone) throws Exception;

    }

    private final FieldAdapterFactory adapters;

    private final TypeCache<Counters> steps;

    /**
     * The copying of the counters of one class.
     */
    static final class Counters {

        /**
         * The class.
         */
        final Class<?> type;

        private final List<Step> steps;

        private Counters(Class<?> type, List<Step> steps) {
            this.type = type;
            this.steps = steps;
        }

        /**
         * Copies the counters of the original container of the class into its rebuilt clone.
         *
         * @param original original container
         * @param clone rebuilt clone
         * @throws Exception if a field cannot be read or written
         */
        @HotPath("every rebuilt container")
        void copy(Object original, Object clone) throws Exception {
            for (Step step : steps) {
                step.copy(original, clone);
            }
        }

    }

    /**
     * Creates the copier of the counters.
     *
     * @param adapters field adapters of the toolset
     * @param caches where the steps are cached
     */
    ModCounts(FieldAdapterFactory adapters, TypeCache.Kind caches) {
        this.adapters = adapters;
        this.steps = caches.create(this::steps);
    }

    /**
     * Copies the counters of the original container into its rebuilt clone.
     *
     * @param original original container
     * @param clone rebuilt clone
     * @throws Exception if a field cannot be read or written
     */
    void copy(Object original, Object clone) throws Exception {
        steps.get(original.getClass()).copy(original, clone);
    }

    /**
     * Returns the copying of the counters of the class.
     *
     * @param type class of containers
     * @return copying of the counters
     */
    Counters of(Class<?> type) {
        return steps.get(type);
    }

    private Counters steps(Class<?> type) {
        List<Step> result = new ArrayList<>();
        for (Class<?> current = type; current != null && current.getName().startsWith("java.util.");
            current = current.getSuperclass()) {
            field(current, MOD_COUNT).filter(field -> field.getType() == int.class).flatMap(adapters::newAdapter)
                .ifPresent(adapter -> result.add((original, clone) -> adapter.setInt(clone, adapter.getInt(original))));
            String backing = BACKING_MAPS.get(current);
            if (backing != null) {
                field(current, backing).flatMap(adapters::newAdapter).ifPresent(adapter -> result.add((original, clone) -> {
                    Object map = adapter.getObject(original);
                    Object cloneMap = adapter.getObject(clone);
                    if (map != null && cloneMap != null && map.getClass() == cloneMap.getClass()) {
                        copy(map, cloneMap);
                    }
                }));
            }
        }
        return new Counters(type, Collections.unmodifiableList(result));
    }

    private static Optional<Field> field(Class<?> type, String name) {
        try {
            return Optional.of(type.getDeclaredField(name));
        }
        catch (NoSuchFieldException e) {
            return Optional.empty();
        }
    }

}
