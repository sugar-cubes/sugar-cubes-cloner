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
package io.github.sugarcubes.cloner.platform;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.util.Optional;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.unsafe.UnsafeBridge;
import static io.github.sugarcubes.cloner.util.ClonerExceptionUtils.replaceException;

/**
 * The trusted lookup {@code MethodHandles.Lookup.IMPL_LOOKUP}, which has access to any member of any class.
 */
final class TrustedLookup {

    private static final String FIELD = "IMPL_LOOKUP";

    /**
     * The lookup read by reflection when first needed.
     */
    private static final class ByReflection {

        static final MethodHandles.Lookup LOOKUP = replaceException(() -> {
            Field field = MethodHandles.Lookup.class.getDeclaredField(FIELD);
            field.setAccessible(true);
            return (MethodHandles.Lookup) field.get(null);
        });

    }

    /**
     * Reads the lookup by reflection, which needs {@code java.base/java.lang.invoke} opened to the cloner on JDK 9+,
     * see {@link LowLevelAccess#trustedLookup()}.
     *
     * @return trusted lookup
     * @throws ExceptionInInitializerError on the first failure, {@link NoClassDefFoundError} on the next ones
     */
    static MethodHandles.Lookup byReflection() {
        return ByReflection.LOOKUP;
    }

    /**
     * Reads the lookup by {@code Unsafe}, which needs no opened packages.
     *
     * @param unsafe Unsafe bridge
     * @return trusted lookup
     */
    static MethodHandles.Lookup byUnsafe(UnsafeBridge unsafe) {
        return replaceException(() -> {
            Field field = MethodHandles.Lookup.class.getDeclaredField(FIELD);
            return (MethodHandles.Lookup) unsafe.getObject(unsafe.staticFieldBase(field), unsafe.staticFieldOffset(field));
        });
    }

    /**
     * Returns the lookup read by reflection, if {@code java.base/java.lang.invoke} is opened to the cloner.
     *
     * @return trusted lookup or empty
     */
    static Optional<MethodHandles.Lookup> tryByReflection() {
        try {
            return Optional.of(JdkPlatform.current().lowLevelAccess().trustedLookup());
        }
        catch (LinkageError e) {
            // java.lang.invoke is not opened to the cloner
            return Optional.empty();
        }
    }

    /**
     * Returns the lookup read by {@code Unsafe}, if the JVM has it and allows its memory access.
     *
     * @return trusted lookup or empty
     */
    static Optional<MethodHandles.Lookup> tryByUnsafe() {
        try {
            return Optional.of(byUnsafe(JdkPlatform.current().lowLevelAccess().unsafeBridge()));
        }
        catch (ClonerException | LinkageError e) {
            // no Unsafe, or its memory access denied
            return Optional.empty();
        }
    }

    /**
     * Returns the lookup: read by reflection, else by {@code Unsafe} if the caller may access memory so.
     *
     * @param unsafe tells whether the lookup may be read by {@code Unsafe}
     * @return trusted lookup or empty
     */
    static Optional<MethodHandles.Lookup> find(boolean unsafe) {
        Optional<MethodHandles.Lookup> byReflection = tryByReflection();
        return byReflection.isPresent() || !unsafe ? byReflection : tryByUnsafe();
    }

    private TrustedLookup() {
    }

}
