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
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import io.github.sugarcubes.cloner.Toolset;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.InstanceAllocator;
import io.github.sugarcubes.cloner.spi.InstanceAllocatorFactory;

/**
 * Allocators for the generated copiers, which do not write {@code null} to a non-final reference field: the field of an
 * allocated object is {@code null} already. After a constructor it may be not, so it is cleared here, and an object
 * which is only allocated costs nothing more.
 *
 * @author Maxim Butov
 */
final class ClearingAllocatorFactory implements InstanceAllocatorFactory {

    private final Toolset toolset;

    private final InstanceAllocatorFactory allocators;

    /**
     * Creates the factory.
     *
     * @param toolset toolset with the allocators
     */
    ClearingAllocatorFactory(Toolset toolset) {
        this.toolset = toolset;
        this.allocators = toolset.getAllocatorFactory();
    }

    @Override
    public <T> Optional<InstanceAllocator<T>> newAllocator(Class<T> type) {
        Optional<InstanceAllocator<T>> allocator = allocators.newAllocator(type);
        return allocator.isPresent() && allocators.invokesConstructor(type) ? Optional.of(clearing(type, allocator.get()))
            : allocator;
    }

    @Override
    public boolean invokesConstructor() {
        return allocators.invokesConstructor();
    }

    @Override
    public boolean invokesConstructor(Class<?> type) {
        return allocators.invokesConstructor(type);
    }

    private <T> InstanceAllocator<T> clearing(Class<T> type, InstanceAllocator<T> allocator) {
        List<FieldAdapter> list = new ArrayList<>();
        for (Class<?> declaring = type; declaring != null; declaring = declaring.getSuperclass()) {
            for (Field field : toolset.getReflection().getDeclaredFields(declaring)) {
                if (!field.getType().isPrimitive() && (field.getModifiers() & (Modifier.STATIC | Modifier.FINAL)) == 0) {
                    toolset.getFieldAdapterFactory().newAdapter(field).ifPresent(list::add);
                }
            }
        }
        FieldAdapter[] references = list.toArray(new FieldAdapter[0]);
        return () -> {
            T instance = allocator.newInstance();
            for (FieldAdapter reference : references) {
                reference.setObject(instance, null);
            }
            return instance;
        };
    }

}
