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
package io.github.sugarcubes.cloner.allocation;

import java.io.Serializable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Optional;

import io.github.sugarcubes.cloner.spi.InstanceAllocator;
import io.github.sugarcubes.cloner.spi.InstanceAllocatorFactory;
import io.github.sugarcubes.cloner.util.ClassUtils;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;
import io.github.sugarcubes.cloner.util.Lazy;
import sun.reflect.ReflectionFactory;

/**
 * Creates instances with {@code sun.reflect.ReflectionFactory} of the {@code jdk.unsupported} module, the mechanism of
 * deserialization: the constructor of {@link Object} only is called. Needs neither {@code Unsafe}, nor opened
 * packages, nor additional libraries; a critical internal API (JEP 260).
 *
 * <p>JDK 28 refuses to create instances of classes which are not {@link Serializable} this way, unless started with
 * {@code -Djdk.reflect.allowNonSerializableConstruction=true}, which a later JDK will ignore. Then only the classes
 * whose superclasses are all serializable get allocators, by the constructor of deserialization, which also calls only
 * the constructor of {@link Object}; the next mechanism of the toolset creates the others.</p>
 *
 * @author Maxim Butov
 */
public final class ReflectionFactoryAllocatorFactory implements InstanceAllocatorFactory {

    private static final String REFLECTION_FACTORY = "sun.reflect.ReflectionFactory";

    private final ReflectionFactory reflectionFactory = ReflectionFactory.getReflectionFactory();

    private final Constructor<Object> objectConstructor =
        ClonerExceptionUtils.replaceException(() -> Object.class.getDeclaredConstructor());

    /**
     * {@code newConstructorForSerialization(Class)} of JDK 9+, found when the JDK refuses the method with a constructor.
     */
    private final Lazy<Method> serializationConstructor = new Lazy<>(() -> ClonerExceptionUtils.replaceException(
        () -> ReflectionFactory.class.getMethod("newConstructorForSerialization", Class.class)));

    /**
     * Whether the JDK refuses to create instances of classes which are not serializable (JDK 28+).
     */
    private volatile boolean refused;

    /**
     * Tells whether the mechanism is available: a runtime image may lack the {@code jdk.unsupported} module.
     *
     * @return {@code true} if the mechanism can be used
     */
    public static boolean isAvailable() {
        return ClassUtils.isClassAvailable(REFLECTION_FACTORY);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> Optional<InstanceAllocator<T>> newAllocator(Class<T> type) {
        if (!ClassUtils.isAllocatable(type)) {
            return Optional.empty();
        }
        Constructor<T> constructor = constructor(type);
        if (constructor == null) {
            return Optional.empty();
        }
        // null instead of an empty array of arguments: a method reference would allocate one on every call
        // the allocator runs for every copied object, see "Hot paths" in CONTRIBUTING.md
        return Optional.of(() -> constructor.newInstance((Object[]) null));
    }

    /**
     * Returns the constructor which calls the constructor of {@link Object} only, created once per type, already
     * accessible.
     *
     * @return constructor, or {@code null} if the JDK refuses to create it
     */
    @SuppressWarnings("unchecked")
    private <T> Constructor<T> constructor(Class<T> type) {
        if (!refused) {
            try {
                return (Constructor<T>) reflectionFactory.newConstructorForSerialization(type, objectConstructor);
            }
            catch (UnsupportedOperationException e) {
                // JDK 28+ without -Djdk.reflect.allowNonSerializableConstruction=true
                refused = true;
            }
        }
        for (Class<?> superclass = type; superclass != Object.class; superclass = superclass.getSuperclass()) {
            if (!Serializable.class.isAssignableFrom(superclass)) {
                // the constructor of deserialization would call the constructor of this superclass
                return null;
            }
        }
        return (Constructor<T>) ClonerExceptionUtils.replaceException(
            () -> serializationConstructor.get().invoke(reflectionFactory, type));
    }

}
