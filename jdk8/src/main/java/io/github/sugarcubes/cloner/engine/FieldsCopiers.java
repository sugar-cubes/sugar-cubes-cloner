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
import java.util.Arrays;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.function.Supplier;

import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.Toolset;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;
import io.github.sugarcubes.cloner.generation.CopierGenerator;
import io.github.sugarcubes.cloner.generation.GeneratedFieldsCopier;
import io.github.sugarcubes.cloner.platform.JdkPlatform;
import io.github.sugarcubes.cloner.spi.FieldsModel;
import io.github.sugarcubes.cloner.spi.InstanceAllocatorFactory;
import io.github.sugarcubes.cloner.util.Lazy;
import io.github.sugarcubes.cloner.util.TypeCache;

/**
 * Copiers by fields of the types, in the normal and in the shallow mode: generated if copiers are generated and the
 * copier of the type can be generated, otherwise {@link FieldsCopier}. The copier of a class has the copier of its
 * super class.
 *
 * @author Maxim Butov
 */
final class FieldsCopiers {

    private final Toolset toolset;

    private final CopyPolicy<Field> fieldPolicy;

    /**
     * Values of fields, which have priority over the field policy.
     */
    private final FieldValues fieldValues;

    /**
     * Tells whether all values of a field of the declared type are shared, so the field is copied as is.
     */
    private final Predicate<Class<?>> sharesValues;

    /**
     * Generator of copiers by fields, empty if they are not generated.
     */
    private final Optional<CopierGenerator> generator;

    private final InstanceAllocatorFactory allocators;

    private final TypeCache<TwoPhaseObjectCopier<?>> deepCopiers;

    private final TypeCache<TwoPhaseObjectCopier<?>> shallowCopiers;

    /**
     * Creates the copiers by fields.
     *
     * @param toolset low-level tools
     * @param fieldPolicy field policy
     * @param fieldValues values of fields, which have priority over the field policy
     * @param sharesValues tells whether all values of a field of the declared type are shared
     * @param generated whether copiers by fields are generated
     * @param caches where the copiers are cached
     */
    FieldsCopiers(Toolset toolset, CopyPolicy<Field> fieldPolicy, FieldValues fieldValues,
        Predicate<Class<?>> sharesValues, boolean generated, TypeCache.Kind caches) {
        this.toolset = toolset;
        this.fieldPolicy = fieldPolicy;
        this.fieldValues = fieldValues;
        this.sharesValues = sharesValues;
        this.generator = generated ? CopierGenerator.instance() : Optional.empty();
        this.allocators = generator.isPresent() ? new ClearingAllocatorFactory(toolset) : toolset.getAllocatorFactory();
        this.deepCopiers = caches.create(type -> create(type, false));
        this.shallowCopiers = caches.create(type -> create(type, true));
    }

    /**
     * Returns the copier by fields of the type, creates it and the copiers of the super classes if needed.
     *
     * @param type object type
     * @param shallow shallow mode
     * @return copier
     */
    TwoPhaseObjectCopier<?> get(Class<?> type, boolean shallow) {
        TypeCache<TwoPhaseObjectCopier<?>> cache = shallow ? shallowCopiers : deepCopiers;
        TwoPhaseObjectCopier<?> copier = cache.getIfPresent(type);
        if (copier != null) {
            return copier;
        }
        // the copier of the super class first: the creation of the copier of the class only gets it
        Class<?> superType = type.getSuperclass();
        if (superType != null) {
            get(superType, shallow);
        }
        return cache.get(type);
    }

    /**
     * Returns the copier by fields created when first needed: making fields of JDK classes accessible needs opened
     * packages.
     *
     * @param type object type
     * @param shallow shallow mode
     * @param <T> object type
     * @return supplier of the copier
     */
    @SuppressWarnings("unchecked")
    <T> Supplier<TwoPhaseObjectCopier<T>> lazy(Class<?> type, boolean shallow) {
        return new Lazy<>(() -> (TwoPhaseObjectCopier<T>) get(type, shallow));
    }

    /**
     * Returns the values of the static fields of the class read by its generated copier, if the class has one.
     *
     * @param type class
     * @return values
     */
    Optional<Object[]> generatedStaticValues(Class<?> type) {
        TwoPhaseObjectCopier<?> copier = deepCopiers.getIfPresent(type);
        if (copier == null) {
            copier = shallowCopiers.getIfPresent(type);
        }
        return copier instanceof GeneratedFieldsCopier
            ? Optional.of(((GeneratedFieldsCopier<?>) copier).staticValues()) : Optional.empty();
    }

    /**
     * Creates the copier by fields of the type with the copier of its super class, created before.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private TwoPhaseObjectCopier<?> create(Class<?> type, boolean shallow) {
        Class<?> superType = type.getSuperclass();
        TwoPhaseObjectCopier<?> parent = superType != null ? get(superType, shallow) : null;
        FieldsModel<?> model = new FieldsModel<>(type, toolset.getReflection(), allocators,
            toolset.getFieldAdapterFactory());
        CopyPolicy<Field> policy = shallow ? PolicyChain.orElse(fieldPolicy, CopyAction.ORIGINAL) : fieldPolicy;
        // values of immutable final types are copied as is, without asking the context
        CopyPolicy<Field> effective = field -> {
            CopyAction action = policy.getAction(field);
            if (action != CopyAction.DEFAULT) {
                return action;
            }
            if (JdkPlatform.current().typeKinds().isDiscarded(field)) {
                return CopyAction.CLEAR;
            }
            return sharesValues.test(field.getType()) ? CopyAction.ORIGINAL : action;
        };
        // values of fields and cleared primitive fields are written by the copier by fields
        boolean generatable = Arrays.stream(model.getFields()).noneMatch(field -> fieldValues.valueOf(field) != null
            || (field.getType().isPrimitive() && effective.getAction(field) == CopyAction.CLEAR));
        Optional<TwoPhaseObjectCopier<?>> generated = generatable ? generated(model, effective, parent)
            : Optional.empty();
        return generated.orElseGet(() -> new FieldsCopier<>(parent, model, effective, fieldValues, false));
    }

    /**
     * Generates the copier of the fields declared by the type if copiers are generated.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private Optional<TwoPhaseObjectCopier<?>> generated(FieldsModel model, CopyPolicy<Field> policy,
        TwoPhaseObjectCopier<?> parent) {
        TwoPhaseObjectCopier withFields = FieldsCopier.withFields(parent);
        return generator.flatMap(copierGenerator -> (Optional) copierGenerator.generate(model, policy, withFields,
            toolset.usesUnsafeMemoryAccess()));
    }

}
