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

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.Toolset;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.ClassUtils;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;
import io.github.sugarcubes.cloner.util.HotPath;
import io.github.sugarcubes.cloner.util.TypeCache;

/**
 * Copier provider implementation: applies the object policy, the type policy and the predefined copiers, then
 * chooses the copier by the kind of the type (see {@link TypeCopiers}).
 *
 * @author Maxim Butov
 */
public final class ReflectionCopierProvider implements CopierProvider {

    /**
     * Toolset.
     */
    private final Toolset toolset;

    /**
     * Object policy.
     */
    private final CopyPolicy<Object> objectPolicy;

    /**
     * The types whose copiers are chosen per object.
     */
    private final ObjectChoices objectChoices;

    /**
     * Whether some objects have predefined clones which have priority over their types, see {@link ObjectChoices}:
     * not so in most cloners.
     */
    private final boolean predefined;

    /**
     * Type policy.
     */
    private final CopyPolicy<Class<?>> typePolicy;

    /**
     * Cache of copiers.
     */
    private final TypeCache<ObjectCopier<?>> copiers;

    /**
     * Copiers of the objects which are copied by default whatever the type policy says, see
     * {@link #copierByDefault(Class)}.
     */
    private final TypeCache<ObjectCopier<?>> copiersByDefault;

    /**
     * Types of the predefined copiers.
     */
    private final Set<Class<?>> customCopierTypes;

    /**
     * Copiers chosen by the kinds of the types.
     */
    private final TypeCopiers typeCopiers;

    /**
     * Adapters of the fields written by holes of copy constructors, by the declaring classes.
     */
    private final HoleFields holeFields;

    /**
     * Constants of classes.
     */
    private final ClassConstants classConstants;

    /**
     * References of the originals, see {@link #references()}.
     */
    private final References references;

    private ReflectionCopierProvider(Builder builder) {
        this.toolset = builder.toolset;
        this.objectPolicy = builder.objectPolicy;
        this.objectChoices = new ObjectChoices(objectPolicy != null, builder.predefined);
        this.predefined = objectChoices.hasPredefined();
        this.typePolicy = builder.typePolicy;
        // the copiers by fields ask whether values are shared (the cache of copiers) only when they are created
        FieldsCopiers fieldsCopiers = new FieldsCopiers(toolset, builder.fieldPolicy, builder.fieldValues,
            this::sharesValues, builder.generatedCopiers, builder.caches);
        ModelCopiers models = new ModelCopiers(toolset, builder.fieldPolicy, builder.fieldValues,
            builder.copyConstructors, fieldsCopiers, builder.caches);
        this.typeCopiers = new TypeCopiers(toolset, typePolicy, builder.shallows, models, objectChoices::appliesTo);
        this.copiers = builder.caches.create(
            type -> processAction(typePolicy.getAction(type), () -> typeCopiers.find(type)));
        this.copiersByDefault = builder.caches.create(this::copierByDefault);
        builder.copiers.forEach((type, copier) -> this.copiers.putIfAbsent(type, UserCopiers.of(copier)));
        this.customCopierTypes = new HashSet<>(builder.copiers.keySet());
        this.holeFields = new HoleFields(toolset.getFieldAdapterFactory(), builder.caches);
        this.references = new References(toolset.getFieldAdapterFactory(), builder.caches);
        this.classConstants = new ClassConstants(toolset.getFieldAdapterFactory(), fieldsCopiers::generatedStaticValues,
            value -> !isConstant(value), this::isCreatedByApi, !builder.sharedConstants, builder.caches);
    }

    /**
     * Creates the builder of a provider.
     *
     * @param toolset low-level tools
     * @return builder
     */
    public static Builder builder(Toolset toolset) {
        return new Builder(toolset);
    }

    /**
     * Returns the constants of the type which clones share: the values of the {@code static final} reference fields
     * of the class and its superclasses, except values shared anyway (immutable values, enums, empty arrays, ...),
     * values copied as the configuration says (an action of the type or of the object, a copier of the type) and
     * collections which may change, see {@link ClassConstants}. A class of the JDK whose objects are rebuilt by their
     * API or cloned by their {@code clone()} has none: the JDK gives the clones its sentinels itself. If the sharing
     * of constants is disabled, the constants of the classes of the JDK remain: the JDK compares them by identity,
     * a copy of a sentinel breaks the clone.
     *
     * @param type type of an object being copied
     * @return constants
     */
    @Override
    public Object[] constantsOf(Class<?> type) {
        return classConstants.of(type);
    }

    @Override
    public boolean keepsConstants(Class<?> type) {
        return classConstants.areKept(type);
    }

    @Override
    public References references() {
        return references;
    }

    /**
     * Tells whether the objects of the type are created by the API of their class of the JDK or by its
     * {@code clone()}, not by their fields: the JDK gives the clones its sentinels itself.
     */
    private boolean isCreatedByApi(Class<?> type) {
        if (!ClassUtils.isJdkClass(type)) {
            return false;
        }
        ObjectCopier<?> copier = copiers.get(type);
        return copier instanceof ContainerCopier || copier instanceof ValuesCopier || copier == ObjectCopier.CLONEABLE;
    }

    /**
     * Returns the constants of a class named by the configuration, also of a class of the JDK, whether or not the
     * constants of the copied classes are shared.
     *
     * @param type class
     * @return constants
     */
    public Object[] constantsOfNamed(Class<?> type) {
        return classConstants.ofNamed(type);
    }

    /**
     * Reads a static field by the field adapters of the toolset.
     *
     * @param field static field
     * @return value, may be {@code null}
     * @throws ClonerException if the toolset cannot read the field
     */
    public Object staticValue(Field field) {
        FieldAdapter adapter = toolset.getFieldAdapterFactory().newAdapter(field)
            .orElseThrow(() -> ClonerExceptionUtils.inaccessibleField("read", field));
        ClassUtils.initialize(field.getDeclaringClass());
        return ClonerExceptionUtils.replaceException(() -> adapter.getObject(null));
    }

    /**
     * Tells whether a value of a static final field is a constant: it is not shared anyway and its copying is not
     * configured.
     */
    private boolean isConstant(Object value) {
        Class<?> type = value.getClass();
        if (type.isArray() ? Array.getLength(value) == 0 : typeCopiers.sharesInstances(type)) {
            return false;
        }
        CopyAction action = objectPolicy != null ? PolicyChain.decision(objectPolicy, value) : null;
        return (action != null ? action : typePolicy.getAction(type)) == CopyAction.DEFAULT
            && !customCopierTypes.contains(type) && !typeCopiers.hasConfiguredCopying(type);
    }

    @HotPath("every object in the parallel and the recursive modes and with an object policy")
    @Override
    @SuppressWarnings("unchecked")
    public <T> ObjectCopier<T> findCopier(T original) {
        if (predefined && objectChoices.isPredefined(original)) {
            return (ObjectCopier<T>) ObjectChoices.PREDEFINED;
        }
        if (objectPolicy != null) {
            CopyAction action = PolicyChain.decision(objectPolicy, original);
            if (action != null) {
                return (ObjectCopier<T>) processAction(action, () -> copiersByDefault.get(original.getClass()));
            }
        }
        return (ObjectCopier<T>) copiers.get(original.getClass());
    }

    /**
     * Returns the copier of an object of the type of which the configuration says that it is copied by default: the
     * action of an object has priority over the policy of its type. A copier set for the type creates copies too.
     */
    private ObjectCopier<?> copierByDefault(Class<?> type) {
        return customCopierTypes.contains(type) || typePolicy.getAction(type) == CopyAction.DEFAULT
            ? copiers.get(type) : typeCopiers.find(type);
    }

    /**
     * Returns the copier of the type unless an object policy chooses per object or the type is not copied.
     *
     * @param type type of an object being copied
     * @return copier or {@code null}
     */
    @Override
    public ObjectCopier<?> typeCopier(Class<?> type) {
        if (objectChoices.appliesTo(type)) {
            return null;
        }
        ObjectCopier<?> copier = copiers.get(type);
        // the context decides per object whether to refuse
        return copier instanceof UncopyableCopier ? null : copier;
    }

    /**
     * Object copier for {@link CopyAction#CLEAR} or {@link CopyAction#ORIGINAL} can be returned instantly. For the
     * {@link CopyAction#DEFAULT} action #defaultCopierSupplier will be called.
     *
     * @param action copy action
     * @param defaultCopierSupplier supplier of default copier
     * @return object copier
     */
    @HotPath("every object with an object policy")
    private static ObjectCopier<?> processAction(CopyAction action, Supplier<ObjectCopier<?>> defaultCopierSupplier) {
        switch (action) {
            case CLEAR:
                return ObjectCopier.NULL;
            case ORIGINAL:
                return ObjectCopier.NOOP;
            case DEFAULT:
                return defaultCopierSupplier.get();
            default:
                throw Checks.mustNotHappen();
        }
    }

    /**
     * Tells whether every value of a field of the declared type is copied as is, so the field may be copied as
     * {@link CopyAction#ORIGINAL}: the type is an enum, or no object policy decides per object, the type is exact (all
     * values are of this very class) and its copier is {@link ObjectCopier#NOOP}. Decided without creating copiers: it
     * is called while a copier is being created.
     *
     * @param type declared type of a field
     * @return {@code true} if the values are always shared
     */
    private boolean sharesValues(Class<?> type) {
        if (EnumSettings.isEnum(type)) {
            // the policy shares enums and refuses another action by the name of the enum
            return typePolicy.getAction(type) != CopyAction.CLEAR;
        }
        if (objectChoices.appliesTo(type) || type.isPrimitive() || !TypeCopiers.isExact(type)) {
            return false;
        }
        ObjectCopier<?> known = copiers.getIfPresent(type);
        if (known != null) {
            return known == ObjectCopier.NOOP;
        }
        CopyAction action = typePolicy.getAction(type);
        return action == CopyAction.DEFAULT ? typeCopiers.sharesInstances(type) : action == CopyAction.ORIGINAL;
    }

    @Override
    public HoleFields holeFields() {
        return holeFields;
    }

    /**
     * Builder of {@link ReflectionCopierProvider}. By default the types and the fields are copied by default, there are
     * no values of fields, predefined copiers and shallow-mode types, copiers by fields are generated, copy
     * constructors are used, clones share the constants of classes and the copiers live as long as the provider.
     */
    public static final class Builder {

        private final Toolset toolset;

        private CopyPolicy<Object> objectPolicy;

        private Collection<Object> predefined = Collections.emptyList();

        private CopyPolicy<Class<?>> typePolicy = CopyPolicy.defaultPolicy();

        private CopyPolicy<Field> fieldPolicy = CopyPolicy.defaultPolicy();

        private FieldValues fieldValues = FieldValues.NONE;

        private Map<Class<?>, ObjectCopier<?>> copiers = Collections.emptyMap();

        private Set<Class<?>> shallows = Collections.emptySet();

        private boolean generatedCopiers = true;

        private boolean copyConstructors = true;

        private boolean sharedConstants = true;

        private TypeCache.Kind caches = TypeCache.Kind.INSTANCE;

        private Builder(Toolset toolset) {
            this.toolset = toolset;
        }

        /**
         * Sets the policies.
         *
         * @param objectPolicy object policy, {@code null} if the copiers do not depend on the objects
         * @param typePolicy type policy
         * @param fieldPolicy field policy
         * @return this builder
         */
        public Builder policies(CopyPolicy<Object> objectPolicy, CopyPolicy<Class<?>> typePolicy,
            CopyPolicy<Field> fieldPolicy) {
            this.objectPolicy = objectPolicy;
            this.typePolicy = typePolicy;
            this.fieldPolicy = fieldPolicy;
            return this;
        }

        /**
         * Sets the originals whose predefined clones have priority over their types and over the object policy: the
         * objects which the provider would share or clear otherwise.
         *
         * @param originals originals
         * @return this builder
         */
        Builder predefined(Collection<Object> originals) {
            this.predefined = originals;
            return this;
        }

        /**
         * Sets the values of fields, which have priority over the field policy.
         *
         * @param fieldValues values of fields
         * @return this builder
         */
        public Builder fieldValues(FieldValues fieldValues) {
            this.fieldValues = fieldValues;
            return this;
        }

        /**
         * Sets the predefined copiers.
         *
         * @param copiers copiers by types
         * @return this builder
         */
        public Builder copiers(Map<Class<?>, ObjectCopier<?>> copiers) {
            this.copiers = copiers;
            return this;
        }

        /**
         * Sets the types copied in shallow mode.
         *
         * @param shallows shallow-mode types
         * @return this builder
         */
        public Builder shallows(Set<Class<?>> shallows) {
            this.shallows = shallows;
            return this;
        }

        /**
         * Sets whether copiers by fields are generated.
         *
         * @param generatedCopiers whether copiers by fields are generated
         * @return this builder
         */
        public Builder generatedCopiers(boolean generatedCopiers) {
            this.generatedCopiers = generatedCopiers;
            return this;
        }

        /**
         * Sets whether copy constructors added by the build tools are used.
         *
         * @param copyConstructors whether copy constructors are used
         * @return this builder
         */
        public Builder copyConstructors(boolean copyConstructors) {
            this.copyConstructors = copyConstructors;
            return this;
        }

        /**
         * Sets whether clones share the constants of the classes of the copied objects, see
         * {@link ReflectionCopierProvider#constantsOf(Class)}.
         *
         * @param sharedConstants whether clones share the constants
         * @return this builder
         */
        public Builder sharedConstants(boolean sharedConstants) {
            this.sharedConstants = sharedConstants;
            return this;
        }

        /**
         * Sets where the caches of copiers keep them: {@link TypeCache.Kind#CLASS} for a provider which lives as long
         * as the JVM and is shared by cloners.
         *
         * @param caches kind of the caches
         * @return this builder
         */
        public Builder caches(TypeCache.Kind caches) {
            this.caches = caches;
            return this;
        }

        /**
         * Creates the provider.
         *
         * @return provider
         */
        public ReflectionCopierProvider build() {
            return new ReflectionCopierProvider(this);
        }

    }

}
