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
import java.util.Optional;
import java.util.function.Supplier;

import io.github.sugarcubes.cloner.ToolsetMechanisms.Context;
import io.github.sugarcubes.cloner.ToolsetMechanisms.Mechanism;
import io.github.sugarcubes.cloner.allocation.CompoundInstanceAllocatorFactory;
import io.github.sugarcubes.cloner.allocation.ReflectionFactoryAllocatorFactory;
import io.github.sugarcubes.cloner.allocation.ReflectionInstanceAllocatorFactory;
import io.github.sugarcubes.cloner.allocation.UnsafeAllocatorFactory;
import io.github.sugarcubes.cloner.spi.InstanceAllocator;
import io.github.sugarcubes.cloner.spi.InstanceAllocatorFactory;
import io.github.sugarcubes.cloner.unsafe.UnsafeBridge;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.Lazy;

/**
 * Mechanisms creating instances without constructors ({@link Allocation}) and the constructor fallback, for
 * {@link ToolsetBuilder}.
 *
 * @author Maxim Butov
 */
final class AllocationMechanisms {

    private AllocationMechanisms() {
    }

    /**
     * Returns the mechanism of the variant.
     *
     * @param variant variant
     * @return mechanism
     */
    static Mechanism<InstanceAllocatorFactory> of(Allocation variant) {
        return new Mechanism<>(variant.name(), context -> allocator(variant, context.unsafe));
    }

    /**
     * Returns the allocation by constructors, the default constructor fallback.
     *
     * @return mechanism
     */
    static Mechanism<InstanceAllocatorFactory> constructors() {
        return new Mechanism<>("constructors", context -> new ReflectionInstanceAllocatorFactory(context.reflection));
    }

    /**
     * Returns the default allocators: {@code ReflectionFactory}, {@code Unsafe} if available.
     *
     * @return mechanisms
     */
    static List<Mechanism<InstanceAllocatorFactory>> defaults() {
        List<Mechanism<InstanceAllocatorFactory>> list = new ArrayList<>();
        if (ReflectionFactoryAllocatorFactory.isAvailable()) {
            list.add(new Mechanism<>(Allocation.REFLECTION_FACTORY.name(),
                context -> new ReflectionFactoryAllocatorFactory()));
        }
        // classes which ReflectionFactory refuses (JDK 28+), or no ReflectionFactory at all
        list.add(new Mechanism<>(Allocation.UNSAFE.name() + " if available",
            context -> unsafeIfAvailable(context.unsafe)));
        return list;
    }

    /**
     * Creates the instance allocator factory of the mechanisms, tried in their order.
     *
     * @param mechanisms mechanisms, with the constructor fallback if any
     * @param context context
     * @return factory
     * @throws IllegalStateException if there are no mechanisms
     */
    static InstanceAllocatorFactory factory(List<Mechanism<InstanceAllocatorFactory>> mechanisms,
        Context context) {
        if (mechanisms.isEmpty()) {
            throw new IllegalStateException("No instance allocators: set allocators or enable constructor fallback.");
        }
        List<InstanceAllocatorFactory> factories = ToolsetMechanisms.create(mechanisms, context);
        return factories.size() == 1 ? factories.get(0) : new CompoundInstanceAllocatorFactory(factories);
    }

    private static InstanceAllocatorFactory allocator(Allocation variant, Supplier<UnsafeBridge> unsafe) {
        switch (variant) {
            case REFLECTION_FACTORY:
                if (!ReflectionFactoryAllocatorFactory.isAvailable()) {
                    throw new ClonerException("ReflectionFactory is not available: add the jdk.unsupported module.");
                }
                return new ReflectionFactoryAllocatorFactory();
            case UNSAFE:
                return new UnsafeAllocatorFactory(unsafe.get());
            default:
                throw Checks.mustNotHappen();
        }
    }

    private static InstanceAllocatorFactory unsafeIfAvailable(Supplier<UnsafeBridge> unsafe) {
        Lazy<Optional<InstanceAllocatorFactory>> factory = new Lazy<>(() -> {
            try {
                return Optional.of(new UnsafeAllocatorFactory(unsafe.get()));
            }
            catch (ClonerException e) {
                // e.g. a runtime image without jdk.unsupported
                return Optional.empty();
            }
        });
        return new InstanceAllocatorFactory() {
            @Override
            public <T> Optional<InstanceAllocator<T>> newAllocator(Class<T> type) {
                return factory.get().flatMap(allocators -> allocators.newAllocator(type));
            }
        };
    }

}
