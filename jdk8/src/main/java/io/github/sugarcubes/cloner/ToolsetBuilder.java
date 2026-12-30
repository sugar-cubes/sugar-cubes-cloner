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

import io.github.sugarcubes.cloner.ToolsetMechanisms.Context;
import io.github.sugarcubes.cloner.ToolsetMechanisms.Mechanism;
import io.github.sugarcubes.cloner.spi.FieldAdapterFactory;
import io.github.sugarcubes.cloner.spi.InstanceAllocatorFactory;
import io.github.sugarcubes.cloner.spi.Reflection;
import io.github.sugarcubes.cloner.util.Checks;

/**
 * Builder of {@link Toolset}. Mechanisms are chosen by variants ({@link Allocation}, {@link FieldAccess},
 * {@link ModuleOpening}); the builder creates their implementations for the running JDK and connects them, a variant
 * which is not available fails the build with an explanation. Custom implementations of the {@code spi} interfaces may
 * be set instead.
 *
 * <p>Not set mechanisms are those of {@link Toolsets#conservative()}, they do not depend on the JVM as
 * {@link Toolsets#defaults()} does: no module opening, {@link Allocation#REFLECTION_FACTORY} as instance allocator,
 * {@code Unsafe} for classes which it refuses (JDK 28+), constructors as fallback; reflection field access with
 * {@code Unsafe} for fields which reflection cannot access.</p>
 *
 * <p>Instance allocators create objects without calling constructors, as {@link Object#clone()} does. Constructors
 * may have side effects (registration, counters, validation) which a clone should not repeat, so allocators calling
 * constructors are accepted only as an explicit {@link #constructorFallback(InstanceAllocatorFactory) fallback}
 * for types which no allocator supports.</p>
 *
 * @author Maxim Butov
 */
public final class ToolsetBuilder {

    private Reflection reflection;
    private ModuleOpening moduleOpening = ModuleOpening.NONE;
    private List<Mechanism<InstanceAllocatorFactory>> allocators;
    private InstanceAllocatorFactory constructorFallback;
    private boolean constructorFallbackDisabled;
    private List<Mechanism<FieldAdapterFactory>> fieldAdapters;

    ToolsetBuilder() {
    }

    /**
     * Sets the mechanism opening packages to the cloner for reflection.
     *
     * @param moduleOpening module opening
     * @return same builder instance
     */
    public ToolsetBuilder moduleOpening(ModuleOpening moduleOpening) {
        Checks.argNotNull(moduleOpening, "moduleOpening");
        this.moduleOpening = moduleOpening;
        return this;
    }

    /**
     * Sets custom reflection instead of the default one, which opens packages by {@link #moduleOpening}.
     *
     * @param reflection reflection
     * @return same builder instance
     */
    public ToolsetBuilder reflection(Reflection reflection) {
        Checks.argNotNull(reflection, "reflection");
        this.reflection = reflection;
        return this;
    }

    /**
     * Adds mechanisms creating instances without constructors. Mechanisms and custom allocators are tried in the
     * order of adding; for every type the first one supporting it is used.
     *
     * @param allocation mechanisms in order of preference
     * @return same builder instance
     */
    public ToolsetBuilder allocation(Allocation... allocation) {
        Checks.elementsNotNull(allocation, "allocation");
        List<Mechanism<InstanceAllocatorFactory>> list = allocatorList();
        for (Allocation variant : allocation) {
            list.add(AllocationMechanisms.of(variant));
        }
        return this;
    }

    /**
     * Adds a custom instance allocator factory, which must not call constructors.
     *
     * @param allocator instance allocator factory
     * @return same builder instance
     */
    public ToolsetBuilder allocator(InstanceAllocatorFactory allocator) {
        return allocators(allocator);
    }

    /**
     * Adds custom instance allocator factories, which must not call constructors. Mechanisms and custom allocators
     * are tried in the order of adding; for every type the first one supporting it is used.
     *
     * @param allocators instance allocator factories in order of preference
     * @return same builder instance
     */
    public ToolsetBuilder allocators(InstanceAllocatorFactory... allocators) {
        Checks.elementsNotNull(allocators, "allocators");
        List<Mechanism<InstanceAllocatorFactory>> list = allocatorList();
        for (InstanceAllocatorFactory allocator : allocators) {
            Checks.illegalArg(allocator.invokesConstructor(),
                "%s calls constructors, set it as constructor fallback.", allocator);
            list.add(Mechanism.of(allocator));
        }
        return this;
    }

    private List<Mechanism<InstanceAllocatorFactory>> allocatorList() {
        if (allocators == null) {
            allocators = new ArrayList<>();
        }
        return allocators;
    }

    /**
     * Sets instance allocator factory for types which no allocator supports. It may call constructors.
     *
     * @param constructorFallback instance allocator factory
     * @return same builder instance
     */
    public ToolsetBuilder constructorFallback(InstanceAllocatorFactory constructorFallback) {
        Checks.argNotNull(constructorFallback, "constructorFallback");
        this.constructorFallback = constructorFallback;
        this.constructorFallbackDisabled = false;
        return this;
    }

    /**
     * Disables constructor fallback: types which no allocator supports cannot be cloned.
     *
     * @return same builder instance
     */
    public ToolsetBuilder noConstructorFallback() {
        this.constructorFallback = null;
        this.constructorFallbackDisabled = true;
        return this;
    }

    /**
     * Adds mechanisms reading and writing fields. Mechanisms are tried in the order of adding; for every field the
     * first one able to access it is used. Generated copiers read and write most fields directly, see
     * {@link ReflectionClonerBuilder#generatedCopiers(boolean)}.
     *
     * @param fieldAccess mechanisms in order of preference
     * @return same builder instance
     */
    public ToolsetBuilder fieldAccess(FieldAccess... fieldAccess) {
        Checks.elementsNotNull(fieldAccess, "fieldAccess");
        List<Mechanism<FieldAdapterFactory>> list = fieldAdapterList();
        for (FieldAccess variant : fieldAccess) {
            list.add(FieldAccessMechanisms.of(variant));
        }
        return this;
    }

    /**
     * Adds a custom field adapter factory. Generated copiers bypass it: which fields it reads and writes depends on the
     * JDK, it gets all of them only with {@link ReflectionClonerBuilder#generatedCopiers(boolean)
     * generatedCopiers(false)}.
     *
     * @param fieldAdapter field adapter factory
     * @return same builder instance
     * @deprecated field adapters are an internal part of the cloner and leave the API in 3.0. Choose the mechanisms by
     *     {@link #fieldAccess(FieldAccess...)}; to copy or to change values in your own way, use an
     *     {@link ObjectCopier} of the class or a field action.
     */
    @Deprecated
    public ToolsetBuilder fieldAdapter(FieldAdapterFactory fieldAdapter) {
        return fieldAdapters(fieldAdapter);
    }

    /**
     * Adds custom field adapter factories. Mechanisms and custom adapters are tried in the order of adding.
     * Generated copiers bypass custom adapters, see {@link #fieldAdapter(FieldAdapterFactory)}.
     *
     * @param fieldAdapters field adapter factories in order of preference
     * @return same builder instance
     * @deprecated field adapters are an internal part of the cloner and leave the API in 3.0. Choose the mechanisms by
     *     {@link #fieldAccess(FieldAccess...)}; to copy or to change values in your own way, use an
     *     {@link ObjectCopier} of the class or a field action.
     */
    @Deprecated
    public ToolsetBuilder fieldAdapters(FieldAdapterFactory... fieldAdapters) {
        Checks.elementsNotNull(fieldAdapters, "fieldAdapters");
        List<Mechanism<FieldAdapterFactory>> list = fieldAdapterList();
        for (FieldAdapterFactory fieldAdapter : fieldAdapters) {
            list.add(Mechanism.of(fieldAdapter));
        }
        return this;
    }

    private List<Mechanism<FieldAdapterFactory>> fieldAdapterList() {
        if (fieldAdapters == null) {
            fieldAdapters = new ArrayList<>();
        }
        return fieldAdapters;
    }

    /**
     * Creates the toolset, fails with {@link ClonerException} if a chosen mechanism is not available.
     *
     * @return toolset
     */
    public Toolset build() {
        Checks.illegalArg(reflection != null && moduleOpening != ModuleOpening.NONE,
            "Module opening applies to the default reflection only.");
        Context context = ToolsetMechanisms.context(moduleOpening, reflection);
        List<Mechanism<InstanceAllocatorFactory>> allocators = this.allocators != null
            ? this.allocators
            : AllocationMechanisms.defaults();
        List<Mechanism<FieldAdapterFactory>> fieldAdapters = this.fieldAdapters != null
            ? this.fieldAdapters
            : FieldAccessMechanisms.defaults();
        List<Mechanism<InstanceAllocatorFactory>> allocation = new ArrayList<>(allocators);
        if (!constructorFallbackDisabled) {
            allocation.add(constructorFallback != null ? Mechanism.of(constructorFallback)
                : AllocationMechanisms.constructors());
        }
        Object opening = this.reflection != null ? "custom reflection" : moduleOpening;
        Object fallback = constructorFallbackDisabled ? "none"
            : constructorFallback != null ? constructorFallback : "constructors";
        String description = String.format("Toolset[moduleOpening=%s, allocation=%s, constructorFallback=%s, %s]",
            opening, ToolsetMechanisms.describe(allocators), fallback,
            "fieldAccess=" + ToolsetMechanisms.describe(fieldAdapters));
        boolean unsafeMemoryAccess = moduleOpening == ModuleOpening.UNSAFE || fieldAdapters.stream()
            .anyMatch(mechanism -> mechanism.unsafeMemoryAccess);
        return new Toolset(context.reflection, AllocationMechanisms.factory(allocation, context),
            FieldAccessMechanisms.factory(fieldAdapters, context), unsafeMemoryAccess, description);
    }

}
