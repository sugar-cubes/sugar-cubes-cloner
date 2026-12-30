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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import io.github.sugarcubes.cloner.platform.JdkPlatform;
import io.github.sugarcubes.cloner.spi.Reflection;
import io.github.sugarcubes.cloner.unsafe.UnsafeBridge;
import io.github.sugarcubes.cloner.util.Lazy;

/**
 * Mechanisms of the toolset which {@link ToolsetBuilder} chooses: what they are created from, their descriptions; the
 * mechanisms themselves are {@link AllocationMechanisms} and {@link FieldAccessMechanisms}.
 *
 * @author Maxim Butov
 */
final class ToolsetMechanisms {

    private ToolsetMechanisms() {
    }

    /**
     * What mechanisms are created from.
     */
    static final class Context {

        final JdkPlatform platform;

        final Reflection reflection;

        final Supplier<UnsafeBridge> unsafe;

        private Context(JdkPlatform platform, Reflection reflection, Supplier<UnsafeBridge> unsafe) {
            this.platform = platform;
            this.reflection = reflection;
            this.unsafe = unsafe;
        }

    }

    /**
     * Mechanism to create, with its description.
     *
     * @param <T> type of the mechanism
     */
    static final class Mechanism<T> {

        final String description;

        /**
         * Whether the mechanism reads or writes memory by {@code Unsafe}.
         */
        final boolean unsafeMemoryAccess;

        final Function<Context, T> factory;

        /**
         * Creates the mechanism which does not access memory by {@code Unsafe}.
         *
         * @param description description of the mechanism
         * @param factory creates the mechanism in the context
         */
        Mechanism(String description, Function<Context, T> factory) {
            this(description, false, factory);
        }

        /**
         * Creates the mechanism.
         *
         * @param description description of the mechanism
         * @param unsafeMemoryAccess whether the mechanism reads or writes memory by {@code Unsafe}
         * @param factory creates the mechanism in the context
         */
        Mechanism(String description, boolean unsafeMemoryAccess, Function<Context, T> factory) {
            this.description = description;
            this.unsafeMemoryAccess = unsafeMemoryAccess;
            this.factory = factory;
        }

        /**
         * Returns a custom mechanism, described by itself.
         *
         * @param <T> type of the mechanism
         * @param mechanism mechanism
         * @return mechanism
         */
        static <T> Mechanism<T> of(T mechanism) {
            return new Mechanism<>(String.valueOf(mechanism), context -> mechanism);
        }

    }

    /**
     * Creates the context of the running JDK: {@code Unsafe} is taken when first needed.
     *
     * @param moduleOpening module opening of the default reflection
     * @param reflection custom reflection or {@code null} for the default one
     * @return context
     */
    static Context context(ModuleOpening moduleOpening, Reflection reflection) {
        JdkPlatform platform = JdkPlatform.current();
        Lazy<UnsafeBridge> unsafe = new Lazy<>(() -> unsafeBridge(platform));
        Reflection effective = reflection != null ? reflection
            : platform.lowLevelAccess().reflection(moduleOpening, unsafe);
        return new Context(platform, effective, unsafe);
    }

    /**
     * Describes the mechanisms.
     *
     * @param <T> type of the mechanisms
     * @param mechanisms mechanisms
     * @return description
     */
    static <T> String describe(List<Mechanism<T>> mechanisms) {
        return mechanisms.stream().map(mechanism -> mechanism.description).collect(Collectors.joining(", ", "[", "]"));
    }

    /**
     * Creates the mechanisms.
     *
     * @param <T> type of the mechanisms
     * @param mechanisms mechanisms
     * @param context context
     * @return created mechanisms in the same order
     */
    static <T> List<T> create(List<Mechanism<T>> mechanisms, Context context) {
        List<T> created = new ArrayList<>();
        mechanisms.forEach(mechanism -> created.add(mechanism.factory.apply(context)));
        return created;
    }

    private static UnsafeBridge unsafeBridge(JdkPlatform platform) {
        try {
            return platform.lowLevelAccess().unsafeBridge();
        }
        catch (LinkageError e) {
            throw new ClonerException("Unsafe is not available.", e);
        }
    }

}
