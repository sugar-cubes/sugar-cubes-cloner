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

import java.util.Optional;

import io.github.sugarcubes.cloner.spi.InstanceAllocator;
import io.github.sugarcubes.cloner.spi.InstanceAllocatorFactory;
import io.github.sugarcubes.cloner.unsafe.UnsafeBridge;
import io.github.sugarcubes.cloner.util.ClassUtils;
import sun.misc.Unsafe;

/**
 * Instance allocator factory which uses {@link Unsafe} to create object instance.
 *
 * @author Maxim Butov
 */
public class UnsafeAllocatorFactory implements InstanceAllocatorFactory {

    /**
     * {@link UnsafeBridge} instance.
     */
    private final UnsafeBridge unsafe;

    /**
     * Constructor.
     *
     * @param unsafe {@link UnsafeBridge} instance
     */
    public UnsafeAllocatorFactory(UnsafeBridge unsafe) {
        this.unsafe = unsafe;
    }

    @Override
    public <T> Optional<InstanceAllocator<T>> newAllocator(Class<T> type) {
        if (!ClassUtils.isAllocatable(type)) {
            return Optional.empty();
        }
        // the allocator runs for every copied object, see "Hot paths" in CONTRIBUTING.md
        return Optional.of(() -> unsafe.allocateInstance(type));
    }

}
