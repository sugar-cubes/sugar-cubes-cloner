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
package io.github.sugarcubes.cloner;


/**
 * Entry point of the library: the default cloner and the builder of configured cloners.
 *
 * <pre>{@code
 * // the whole graph: shared references stay shared, cycles stay cycles
 * Order clone = Cloners.clone(order);
 *
 * // a configured cloner, built once and kept: cloners are thread safe
 * Cloner cloner = Cloners.builder()
 *     .typeAction(Predicates.subclass(DataSource.class), CopyAction.ORIGINAL)
 *     .fieldAction(Order.class, "cachedTotal", CopyAction.CLEAR)
 *     .build();
 * Order copy = cloner.clone(order);
 * }</pre>
 *
 * <p>Cloners without configuration share their copiers: {@link #clone(Object)} costs no more than a kept cloner.</p>
 *
 * @author Maxim Butov
 */
public final class Cloners {

    /**
     * Returns a new instance of {@link ReflectionClonerBuilder}.
     *
     * @return reflection cloner builder
     */
    public static ReflectionClonerBuilder builder() {
        return new ReflectionClonerBuilder();
    }

    /**
     * Returns an instance of {@link Cloner} with default settings: sequential mode, {@link Toolsets#defaults()}.
     *
     * @return default cloner
     */
    public static Cloner defaults() {
        return builder().build();
    }

    /**
     * Clones object using {@link #defaults()} cloner.
     *
     * @param <T> object type
     * @param object original object
     * @return clone
     */
    public static <T> T clone(T object) {
        return defaults().clone(object);
    }

    /**
     * Utility class.
     */
    private Cloners() {
    }

}
