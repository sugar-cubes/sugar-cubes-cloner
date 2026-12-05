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
package io.github.sugarcubes.cloner.util;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Values computed per type when first needed, once: concurrent threads which need a value being computed wait for it.
 * A failed computation leaves no value, the next one computes it again.
 *
 * <p>A computation may get values of other caches, but not compute values of its own cache: get the value of the super
 * class first, then compute the value of the class from it ({@link ConcurrentHashMap#computeIfAbsent} must not update
 * the map, on JDK 8 it may loop forever). Computations must not need each other in a cycle: their threads would wait
 * for each other.</p>
 *
 * <p>Two kinds: {@link Kind#INSTANCE} keeps the values in a map of the cache, which lives as long as its owner;
 * {@link Kind#CLASS} keeps them in the classes themselves ({@link ClassValue}), for caches of objects which live as long
 * as the JVM: a class and its values are unloaded together, a cache never keeps a class loader.</p>
 *
 * @param <V> type of the values
 * @author Maxim Butov
 */
public abstract class TypeCache<V> {

    /**
     * Where a cache keeps its values.
     */
    public enum Kind {

        /**
         * In a map of the cache.
         */
        INSTANCE {
            @Override
            public <V> TypeCache<V> create(Function<Class<?>, V> compute) {
                return new MapCache<>(compute);
            }
        },

        /**
         * In the classes, by a {@link ClassValue} of the cache.
         */
        CLASS {
            @Override
            public <V> TypeCache<V> create(Function<Class<?>, V> compute) {
                return new ClassValueCache<>(compute);
            }
        };

        /**
         * Creates a cache.
         *
         * @param <V> type of the values
         * @param compute computes the value of a type, not {@code null}
         * @return cache
         */
        public abstract <V> TypeCache<V> create(Function<Class<?>, V> compute);

    }

    /**
     * Computes the value of a type.
     */
    final Function<Class<?>, V> compute;

    TypeCache(Function<Class<?>, V> compute) {
        this.compute = compute;
    }

    /**
     * Returns the value of the type, computes it if needed.
     *
     * @param type type
     * @return value
     */
    public abstract V get(Class<?> type);

    /**
     * Returns the value of the type if it is computed.
     *
     * @param type type
     * @return value or {@code null}
     */
    public abstract V getIfPresent(Class<?> type);

    /**
     * Sets the value of the type unless it is computed already.
     *
     * @param type type
     * @param value value
     */
    public abstract void putIfAbsent(Class<?> type, V value);

    /**
     * Cache in a map: computes the value of a type once.
     */
    private static final class MapCache<V> extends TypeCache<V> {

        private final Map<Class<?>, V> values = new ConcurrentHashMap<>();

        MapCache(Function<Class<?>, V> compute) {
            super(compute);
        }

        @Override
        public V get(Class<?> type) {
            // get() is faster than computeIfAbsent(), try it first
            V value = values.get(type);
            return value != null ? value : values.computeIfAbsent(type, compute);
        }

        @Override
        public V getIfPresent(Class<?> type) {
            return values.get(type);
        }

        @Override
        public void putIfAbsent(Class<?> type, V value) {
            values.putIfAbsent(type, value);
        }

    }

    /**
     * Cache in the classes: an empty holder per class, set when first needed, so the value is computed outside of
     * {@link ClassValue#computeValue(Class)} and may be absent. The holder computes the value once, concurrent threads
     * wait for it.
     */
    private static final class ClassValueCache<V> extends TypeCache<V> {

        private final ClassValue<OnceReference<V>> holders = new ClassValue<OnceReference<V>>() {
            @Override
            protected OnceReference<V> computeValue(Class<?> type) {
                return new OnceReference<>();
            }
        };

        ClassValueCache(Function<Class<?>, V> compute) {
            super(compute);
        }

        @Override
        public V get(Class<?> type) {
            OnceReference<V> holder = holders.get(type);
            V value = holder.getIfPresent();
            return value != null ? value : holder.get(() -> compute.apply(type));
        }

        @Override
        public V getIfPresent(Class<?> type) {
            return holders.get(type).getIfPresent();
        }

        @Override
        public void putIfAbsent(Class<?> type, V value) {
            holders.get(type).setIfAbsent(value);
        }

    }

}
