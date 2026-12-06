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

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Optional;

import io.github.sugarcubes.cloner.platform.JdkPlatform;
import io.github.sugarcubes.cloner.spi.InstanceAllocator;
import io.github.sugarcubes.cloner.spi.InstanceAllocatorFactory;
import io.github.sugarcubes.cloner.util.ClassUtils;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;

/**
 * Instance allocator factory using {@link MethodHandle} to invoke constructor without parameters.
 * Supports only types which declare such constructor.
 *
 * @author Maxim Butov
 */
public class MethodHandleInstanceAllocatorFactory implements InstanceAllocatorFactory {

    /**
     * Trusted {@link MethodHandles.Lookup} instance.
     */
    private static final MethodHandles.Lookup LOOKUP = JdkPlatform.current().lowLevelAccess().trustedLookup();

    /**
     * Constructor's method type.
     */
    private static final MethodType VOID_METHOD_TYPE = MethodType.methodType(void.class);

    @Override
    public <T> Optional<InstanceAllocator<T>> newAllocator(Class<T> type) {
        if (!ClassUtils.isAllocatable(type) || !ClassUtils.hasNoArgConstructor(type)) {
            return Optional.empty();
        }
        MethodHandle constructor = ClonerExceptionUtils.replaceException(() -> LOOKUP.findConstructor(type, VOID_METHOD_TYPE));
        // the allocator runs for every copied object, see "Hot paths" in CONTRIBUTING.md
        return Optional.of(() -> (T) ClonerExceptionUtils.replaceException(constructor::invoke));
    }

    @Override
    public boolean invokesConstructor() {
        return true;
    }

}
