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
import java.util.function.Supplier;

import io.github.sugarcubes.cloner.ModuleOpening;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.FieldAdapterFactory;
import io.github.sugarcubes.cloner.spi.Reflection;
import io.github.sugarcubes.cloner.unsafe.UnsafeBridge;
import io.github.sugarcubes.cloner.util.Checks;

/**
 * Low-level access: reflection which opens modules, {@code Unsafe}, {@code VarHandle}, the trusted lookup.
 *
 * @author Maxim Butov
 */
public interface LowLevelAccess {

    /**
     * Creates reflection which opens packages to the cloner with the mechanism before making members accessible (JDK
     * 9+), fails with {@link io.github.sugarcubes.cloner.ClonerException} if the mechanism is not available.
     *
     * @param opening module opening mechanism
     * @param unsafe Unsafe bridge, requested only if the mechanism needs it
     * @return reflection
     */
    Reflection reflection(ModuleOpening opening, Supplier<UnsafeBridge> unsafe);

    /**
     * Creates reflection which opens nothing.
     *
     * @return reflection
     */
    default Reflection reflection() {
        return reflection(ModuleOpening.NONE, () -> {
            throw Checks.mustNotHappen();
        });
    }

    /**
     * Returns the bridge to {@code Unsafe}, one per JVM: {@code jdk.internal.misc.Unsafe} on JDK 9+ if it is exported
     * to the cloner, {@code sun.misc.Unsafe} otherwise.
     *
     * @return Unsafe bridge
     * @throws LinkageError if {@code Unsafe} is not available, e.g. in a runtime image without
     *     {@code jdk.unsupported}
     */
    UnsafeBridge unsafeBridge();

    /**
     * Returns the factory of field adapters using {@code VarHandle}, JDK 9+.
     *
     * @return factory or empty on JDK 8
     */
    Optional<FieldAdapterFactory> varHandleFieldAdapters();

    /**
     * Returns the adapter of an instance field whose type or declaring class is a value class: {@code Unsafe} at the
     * offset of the field would take the value which the JVM keeps in it for a reference, and {@code sun.misc.Unsafe}
     * does not give the offset of a field declared by a value class.
     *
     * @param field instance field
     * @return adapter using {@code VarHandle} of the trusted lookup, or empty if the lookup is not available
     */
    default Optional<FieldAdapter> valueFieldAdapter(Field field) {
        return Optional.empty();
    }

    /**
     * Returns the trusted lookup {@code MethodHandles.Lookup.IMPL_LOOKUP}, read by reflection: on JDK 9+ it needs
     * {@code java.base/java.lang.invoke} opened to the cloner, which its agent does here, if it is started.
     *
     * @return trusted lookup
     * @throws LinkageError if the lookup cannot be read
     */
    MethodHandles.Lookup trustedLookup();

    /**
     * Lets the code of a class use a class of the cloner whose package the module of the cloner does not export:
     * the copy constructor which the build tools or the agent add to the class, a copier defined in its nest. On JDK
     * 9+ exports the package to the module of the class, if it is not exported yet, and makes the module read the
     * cloner, which a module of classes being cloned need not require: by the agent of the cloner, if it is started,
     * else as the class by the trusted lookup, if it is available.
     *
     * @param support class of the cloner
     * @param user class whose code uses it
     * @param unsafe tells whether the trusted lookup may be read by {@code Unsafe}
     * @return {@code true} if the module of the class reads the module of the cloner, {@code false} if it does not
     *     and the edge cannot be added
     */
    boolean export(Class<?> support, Class<?> user, boolean unsafe);

    /**
     * Lets the classes of the cloner use the class: on JDK 9+ the module of the cloner reads its module, e.g. ASM on
     * the class path while the cloner is a named module, if it does not read it yet.
     *
     * @param type class which the cloner uses
     */
    default void read(Class<?> type) {
        // no modules
    }

    /**
     * Tells whether the JVM checks the mutation of final fields by deep reflection (JEP 500, JDK 26+): it warns about
     * the first one in a module or denies it, depending on {@code --illegal-final-field-mutation}. {@code Unsafe},
     * JNI and the constructors are not checked.
     *
     * @return {@code true} on JDK 26+
     */
    boolean checksFinalFieldMutation();

    /**
     * Tells whether the stack trace of a throwable which nobody has asked for is kept in a field hidden from
     * reflection (JDK 8): a copy by fields would have an empty stack trace, unless it is built first.
     *
     * @return {@code true} on JDK 8
     */
    boolean hidesStackTraces();

    /**
     * Tells whether the current thread runs a static initializer: a class which it initializes may have its static
     * fields not all set yet, so what is read from them must not be kept.
     *
     * @return {@code true} if a static initializer is on the stack of the current thread
     */
    boolean runsStaticInitializer();

}
