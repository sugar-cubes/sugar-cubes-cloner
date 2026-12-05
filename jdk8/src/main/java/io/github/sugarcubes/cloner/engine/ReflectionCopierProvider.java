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

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.Copyable;
import io.github.sugarcubes.cloner.NoopCopier;
import io.github.sugarcubes.cloner.NullCopier;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.Toolset;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;
import io.github.sugarcubes.cloner.TypeCopier;
import io.github.sugarcubes.cloner.UncopyableObjectException;
import io.github.sugarcubes.cloner.generation.CopierGenerator;
import io.github.sugarcubes.cloner.generation.CopyConstructors;
import io.github.sugarcubes.cloner.generation.GeneratedFieldsCopier;
import io.github.sugarcubes.cloner.platform.JdkPlatform;
import io.github.sugarcubes.cloner.platform.TypeKinds;
import io.github.sugarcubes.cloner.spi.ContainerModel;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.FieldsModel;
import io.github.sugarcubes.cloner.spi.Reflection;
import io.github.sugarcubes.cloner.spi.ValuesModel;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.ClassUtils;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;
import io.github.sugarcubes.cloner.util.Lazy;
import io.github.sugarcubes.cloner.util.TypeCache;

/**
 * Copier provider implementation.
 *
 * @author Maxim Butov
 */
public class ReflectionCopierProvider implements CopierProvider {

    /**
     * Toolset.
     */
    private final Toolset toolset;

    /**
     * Object policy.
     */
    private final CopyPolicy<Object> objectPolicy;

    /**
     * Type policy.
     */
    private final CopyPolicy<Class<?>> typePolicy;

    /**
     * Field policy.
     */
    private final CopyPolicy<Field> fieldPolicy;

    /**
     * Cache of copiers.
     */
    private final TypeCache<ObjectCopier<?>> copiers;

    /**
     * Shallow mode types.
     */
    private final Set<Class<?>> shallows;

    /**
     * Generator of copiers by fields, empty if they are not generated.
     */
    private final Optional<CopierGenerator> generator;

    /**
     * Whether copy constructors added by the build tools are used.
     */
    private final boolean copyConstructors;

    /**
     * Values of fields, which have priority over the field policy.
     */
    private final FieldValues fieldValues;

    /**
     * Adapters of the fields written by holes of copy constructors, by the declaring classes.
     */
    private final TypeCache<Map<Field, FieldAdapter>> holeAdapters;

    /**
     * Copiers by fields.
     */
    private final TypeCache<TwoPhaseObjectCopier<?>> fieldsCopiers;

    /**
     * Copiers by fields in shallow mode.
     */
    private final TypeCache<TwoPhaseObjectCopier<?>> shallowFieldsCopiers;

    /**
     * Copier of the counters of modifications of rebuilt containers, by the field access of the toolset.
     */
    private final ModCounts modCounts;

    /**
     * Types of the predefined copiers.
     */
    private final Set<Class<?>> customCopierTypes;

    /**
     * Constants of classes.
     */
    private final ClassConstants classConstants;

    /**
     * Whether clones share the constants of the classes of the copied objects.
     */
    private final boolean sharedConstants;

    /**
     * Constructor.
     *
     * @param toolset reflection tool set
     * @param objectPolicy object policy
     * @param typePolicy type policy
     * @param fieldPolicy field policy
     * @param copiers predefined copiers
     * @param shallows shallow-mode types
     * @param generatedCopiers whether copiers by fields are generated
     */
    public ReflectionCopierProvider(Toolset toolset, CopyPolicy<Object> objectPolicy, CopyPolicy<Class<?>> typePolicy,
        CopyPolicy<Field> fieldPolicy, Map<Class<?>, ObjectCopier<?>> copiers, Set<Class<?>> shallows,
        boolean generatedCopiers) {
        this(toolset, objectPolicy, typePolicy, fieldPolicy, copiers, shallows, generatedCopiers, true);
    }

    /**
     * Constructor.
     *
     * @param toolset low-level tools
     * @param objectPolicy object policy
     * @param typePolicy type policy
     * @param fieldPolicy field policy
     * @param copiers predefined copiers
     * @param shallows shallow-mode types
     * @param generatedCopiers whether copiers by fields are generated
     * @param copyConstructors whether copy constructors added by the build tools are used
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public ReflectionCopierProvider(Toolset toolset, CopyPolicy<Object> objectPolicy, CopyPolicy<Class<?>> typePolicy,
        CopyPolicy<Field> fieldPolicy, Map<Class<?>, ObjectCopier<?>> copiers, Set<Class<?>> shallows,
        boolean generatedCopiers, boolean copyConstructors) {
        this(toolset, objectPolicy, typePolicy, fieldPolicy, FieldValues.NONE, copiers, shallows, generatedCopiers,
            copyConstructors);
    }

    /**
     * Constructor.
     *
     * @param toolset low-level tools
     * @param objectPolicy object policy
     * @param typePolicy type policy
     * @param fieldPolicy field policy
     * @param fieldValues values of fields, which have priority over the field policy
     * @param copiers predefined copiers
     * @param shallows shallow-mode types
     * @param generatedCopiers whether copiers by fields are generated
     * @param copyConstructors whether copy constructors added by the build tools are used
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public ReflectionCopierProvider(Toolset toolset, CopyPolicy<Object> objectPolicy, CopyPolicy<Class<?>> typePolicy,
        CopyPolicy<Field> fieldPolicy, FieldValues fieldValues, Map<Class<?>, ObjectCopier<?>> copiers,
        Set<Class<?>> shallows, boolean generatedCopiers, boolean copyConstructors) {
        this(toolset, objectPolicy, typePolicy, fieldPolicy, fieldValues, copiers, shallows, generatedCopiers,
            copyConstructors, true);
    }

    /**
     * Constructor.
     *
     * @param toolset low-level tools
     * @param objectPolicy object policy
     * @param typePolicy type policy
     * @param fieldPolicy field policy
     * @param fieldValues values of fields, which have priority over the field policy
     * @param copiers predefined copiers
     * @param shallows shallow-mode types
     * @param generatedCopiers whether copiers by fields are generated
     * @param copyConstructors whether copy constructors added by the build tools are used
     * @param sharedConstants whether clones share the constants of the classes of the copied objects, see
     *     {@link #constantsOf(Class)}
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public ReflectionCopierProvider(Toolset toolset, CopyPolicy<Object> objectPolicy, CopyPolicy<Class<?>> typePolicy,
        CopyPolicy<Field> fieldPolicy, FieldValues fieldValues, Map<Class<?>, ObjectCopier<?>> copiers,
        Set<Class<?>> shallows, boolean generatedCopiers, boolean copyConstructors, boolean sharedConstants) {
        this(toolset, objectPolicy, typePolicy, fieldPolicy, fieldValues, copiers, shallows, generatedCopiers,
            copyConstructors, sharedConstants, TypeCache.Kind.INSTANCE);
    }

    /**
     * Constructor.
     *
     * @param toolset low-level tools
     * @param objectPolicy object policy
     * @param typePolicy type policy
     * @param fieldPolicy field policy
     * @param fieldValues values of fields, which have priority over the field policy
     * @param copiers predefined copiers
     * @param shallows shallow-mode types
     * @param generatedCopiers whether copiers by fields are generated
     * @param copyConstructors whether copy constructors added by the build tools are used
     * @param sharedConstants whether clones share the constants of the classes of the copied objects, see
     *     {@link #constantsOf(Class)}
     * @param caches where the caches of copiers keep them: {@link TypeCache.Kind#CLASS} for a provider which lives as
     *     long as the JVM and is shared by cloners
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public ReflectionCopierProvider(Toolset toolset, CopyPolicy<Object> objectPolicy, CopyPolicy<Class<?>> typePolicy,
        CopyPolicy<Field> fieldPolicy, FieldValues fieldValues, Map<Class<?>, ObjectCopier<?>> copiers,
        Set<Class<?>> shallows, boolean generatedCopiers, boolean copyConstructors, boolean sharedConstants,
        TypeCache.Kind caches) {
        this.copiers = caches.create(this::findCopier);
        this.holeAdapters = caches.create(type -> new ConcurrentHashMap<>());
        this.fieldsCopiers = caches.create(type -> createFieldsCopier(type, false));
        this.shallowFieldsCopiers = caches.create(type -> createFieldsCopier(type, true));
        this.fieldValues = fieldValues;
        this.copyConstructors = copyConstructors;
        this.toolset = toolset;
        this.objectPolicy = objectPolicy;
        this.typePolicy = typePolicy;
        this.fieldPolicy = fieldPolicy;
        copiers.forEach(this.copiers::putIfAbsent);
        this.customCopierTypes = new HashSet<>(copiers.keySet());
        this.sharedConstants = sharedConstants;
        this.shallows = shallows;
        this.generator = generatedCopiers ? CopierGenerator.instance() : Optional.empty();
        this.modCounts = new ModCounts(toolset.getFieldAdapterFactory(), caches);
        this.classConstants = new ClassConstants(toolset.getFieldAdapterFactory(), this::generatedStaticValues,
            value -> !isConstant(value), caches);
    }

    /**
     * Returns the constants of the type which clones share, if enabled: the values of the {@code static final}
     * reference fields of the class and its superclasses (not of the JDK), except values shared anyway (immutable
     * values, enums, empty arrays, ...), values copied as the configuration says (an action of the type or of the
     * object, a copier of the type) and collections which may change, see {@link ClassConstants}.
     *
     * @param type type of an object being copied
     * @return constants
     */
    @Override
    public Object[] constantsOf(Class<?> type) {
        return sharedConstants ? classConstants.of(type) : ClassConstants.NONE;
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
            .orElseThrow(() -> new ClonerException(String.format("Cannot read field %s: open its package to the cloner "
            + "with --add-opens JVM option or use a toolset with Unsafe field access, which reads static fields.",
            field)));
        ClassUtils.initialize(field.getDeclaringClass());
        return ClonerExceptionUtils.replaceException(() -> adapter.getObject(null));
    }

    /**
     * Tells whether a value of a static final field is a constant: it is not shared anyway and its copying is not
     * configured.
     */
    private boolean isConstant(Object value) {
        Class<?> type = value.getClass();
        if (type.isArray() ? Array.getLength(value) == 0 : sharesInstances(type)) {
            return false;
        }
        return typePolicy.getAction(type) == CopyAction.DEFAULT && !customCopierTypes.contains(type)
            && (objectPolicy == null || objectPolicy.getAction(value) == CopyAction.DEFAULT);
    }

    /**
     * Values of the static fields of the class read by its generated copier, if the class has one.
     */
    private Optional<Object[]> generatedStaticValues(Class<?> type) {
        TwoPhaseObjectCopier<?> copier = fieldsCopiers.getIfPresent(type);
        if (copier == null) {
            copier = shallowFieldsCopiers.getIfPresent(type);
        }
        return copier instanceof GeneratedFieldsCopier
            ? Optional.of(((GeneratedFieldsCopier<?>) copier).staticValues()) : Optional.empty();
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> ObjectCopier<T> getCopier(T original) {
        if (objectPolicy != null) {
            return choose(original, processAction(objectPolicy.getAction(original), () -> copiers.get(original.getClass())));
        }
        return choose(original, copiers.get(original.getClass()));
    }

    /**
     * Returns the copier of the type unless an object policy chooses per object.
     *
     * @param type type of an object being copied
     * @return copier or {@code null}
     */
    @Override
    public ObjectCopier<?> typeCopier(Class<?> type) {
        return objectPolicy != null ? null : copiers.get(type);
    }

    /**
     * Returns the copier chosen for the object, if the copier of the type chooses.
     */
    @SuppressWarnings("unchecked")
    private static <T> ObjectCopier<T> choose(T original, ObjectCopier<?> copier) {
        return copier instanceof ChoosingCopier
            ? ((ChoosingCopier<T>) copier).choose(original)
            : (ObjectCopier<T>) copier;
    }

    /**
     * Finds or creates copier if it was not created yet.
     *
     * @param type object type
     * @return copier
     */
    private ObjectCopier<?> findCopier(Class<?> type) {
        return processAction(typePolicy.getAction(type), () -> findCopierForType(type));
    }

    /**
     * Object copier for {@link CopyAction#CLEAR} or {@link CopyAction#ORIGINAL} can be returned instantly. For the
     * {@link CopyAction#DEFAULT} action #defaultCopierSupplier will be called.
     *
     * @param action copy action
     * @param defaultCopierSupplier supplier of default copier
     * @return object copier
     */
    private ObjectCopier<?> processAction(CopyAction action, Supplier<ObjectCopier<?>> defaultCopierSupplier) {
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
     * Finds copier for type.
     *
     * @param type type
     * @return object copier
     */
    private ObjectCopier<?> findCopierForType(Class<?> type) {
        if (sharesInstances(type)) {
            return ObjectCopier.NOOP;
        }
        if (type.isArray()) {
            return new EmptyArraySharingCopier(findArrayCopier(type));
        }
        TypeCopier annotation = type.getDeclaredAnnotation(TypeCopier.class);
        if (annotation != null) {
            return createCopierFromAnnotation(annotation);
        }
        if (Copyable.class.isAssignableFrom(type)) {
            return ObjectCopier.COPYABLE;
        }
        if (isSharedLibraryType(type)) {
            return ObjectCopier.NOOP;
        }
        ObjectCopier<?> jdkCopier = findJdkCopier(type);
        return jdkCopier != null ? jdkCopier : findModelCopier(type);
    }

    /**
     * Tells whether instances of the type are shared by default, without creating any copier: enums, types annotated
     * with {@link NoopCopier}, Kotlin and Scala singletons, meta classes of Groovy, objects of the cloner, loggers,
     * hidden classes without state, immutable objects and objects of the running JVM unless the type is copied in
     * shallow mode. The same order as in {@link #findCopierForType(Class)}.
     *
     * @param type type
     * @return {@code true} if the copier of the type is {@link ObjectCopier#NOOP}
     */
    private boolean sharesInstances(Class<?> type) {
        if (Enum.class.isAssignableFrom(type)) {
            return true;
        }
        if (type.isArray()) {
            return false;
        }
        TypeCopier annotation = type.getDeclaredAnnotation(TypeCopier.class);
        if (annotation != null) {
            return annotation.value() == NoopCopier.class;
        }
        if (Copyable.class.isAssignableFrom(type)) {
            return false;
        }
        if (isSharedLibraryType(type)) {
            return true;
        }
        JdkPlatform platform = JdkPlatform.current();
        // instances of hidden classes without state (e.g. lambdas capturing nothing) are shared
        return (platform.typeKinds().isHidden(type) && !LambdaValuesModel.hasState(type))
            || (!shallows.contains(type)
                && (platform.typeKinds().isImmutable(type) || platform.typeKinds().isRuntime(type)));
    }

    /**
     * Tells whether instances of the type are shared as types of other JVM languages or of libraries: a Kotlin or
     * Scala singleton, compared by identity, a meta class of Groovy, an object of the cloner or a logger.
     */
    private static boolean isSharedLibraryType(Class<?> type) {
        return LanguageTypes.isShared(type) || LibraryTypes.isShared(type);
    }

    /**
     * Tells whether every value of a field of the declared type is copied as is, so the field may be copied as
     * {@link CopyAction#ORIGINAL}: no object policy decides per object, the type is exact (all values are of this very
     * class) and its copier is {@link ObjectCopier#NOOP}. Decided without creating copiers: it is called while a
     * copier is being created.
     *
     * @param type declared type of a field
     * @return {@code true} if the values are always shared
     */
    private boolean sharesValues(Class<?> type) {
        if (objectPolicy != null || type.isPrimitive() || !isExact(type)) {
            return false;
        }
        ObjectCopier<?> known = copiers.getIfPresent(type);
        if (known != null) {
            return known == ObjectCopier.NOOP;
        }
        CopyAction action = typePolicy.getAction(type);
        return action == CopyAction.DEFAULT ? sharesInstances(type) : action == CopyAction.ORIGINAL;
    }

    /**
     * Tells whether values of the declared type are of this very class: a final class or an enum whose constants
     * have no bodies.
     */
    private static boolean isExact(Class<?> type) {
        if (type.isEnum()) {
            return Arrays.stream(type.getEnumConstants()).allMatch(constant -> constant.getClass() == type);
        }
        return Modifier.isFinal(type.getModifiers());
    }

    /**
     * Default copiers of JDK types: instances of hidden classes, immutable objects and objects of the running JVM are
     * shared, uncopyable types fail, some types are cloned with their {@code clone()} method. Applied after the type
     * policy and custom copiers.
     */
    private ObjectCopier<?> findJdkCopier(Class<?> type) {
        TypeKinds kinds = JdkPlatform.current().typeKinds();
        if (kinds.isHidden(type)) {
            return hiddenCopier(type);
        }
        if (kinds.isUncopyable(type)) {
            // neither shared nor copied unless the type policy or a copier says so, even in shallow mode
            throw new UncopyableObjectException(type);
        }
        Optional<String> uncopyable = LanguageTypes.uncopyable(type);
        if (uncopyable.isPresent()) {
            throw new UncopyableObjectException(type, uncopyable.get(), null);
        }
        if (shallows.contains(type)) {
            return null;
        }
        if (kinds.isImmutable(type) || kinds.isRuntime(type)) {
            return ObjectCopier.NOOP;
        }
        return kinds.isCloneable(type) ? ObjectCopier.CLONEABLE : null;
    }

    /**
     * Copier of instances of a hidden class: shared if they have no state (e.g. lambdas capturing nothing), created by
     * the constructor from copied values if they are capturing lambdas, otherwise they cannot be copied.
     */
    private ObjectCopier<?> hiddenCopier(Class<?> type) {
        if (!LambdaValuesModel.hasState(type)) {
            return ObjectCopier.NOOP;
        }
        Optional<? extends LambdaValuesModel<?>> model;
        try {
            model = LambdaValuesModel.of(type, toolset.getReflection());
        }
        catch (ClonerException e) {
            throw new UncopyableObjectException(type, "the lambda captures values, which cannot be read, open the "
                + "package of the lambda to the cloner or use a toolset with module opening", e);
        }
        if (!model.isPresent()) {
            throw new UncopyableObjectException(type, "instances of hidden classes with state are not copied", null);
        }
        return new ValuesCopier<>(model.get(), fieldPolicy, fieldValues, shallows.contains(type));
    }

    /**
     * Finds copier for an array type.
     */
    private ObjectCopier<?> findArrayCopier(Class<?> type) {
        Class<?> componentType = type.getComponentType();
        if (componentType.isPrimitive() || componentType.isEnum()) {
            return ObjectCopier.CLONEABLE;
        }
        if (Modifier.isFinal(componentType.getModifiers()) &&
            typePolicy.getAction(componentType) == CopyAction.ORIGINAL) {
            // there is no mutable subtype of componentType, so, we can shallow clone array
            return ObjectCopier.CLONEABLE;
        }
        return ObjectCopier.OBJECT_ARRAY;
    }

    /**
     * Finds copier by the low-level model of the type: values, container or fields.
     */
    private ObjectCopier<?> findModelCopier(Class<?> type) {
        boolean shallow = shallows.contains(type);
        Optional<ObjectCopier<?>> constructor = shallow ? Optional.empty() : constructorCopier(type);
        if (constructor.isPresent()) {
            return constructor.get();
        }
        Optional<? extends ValuesModel<?>> values = JdkPlatform.current().typeModels().valuesModel(type, toolset.getReflection());
        if (values.isPresent()) {
            return valuesCopier(values.get(), type, shallow);
        }
        Optional<? extends ContainerModel<?>> container = JdkPlatform.current().typeModels().containerModel(type);
        if (container.isPresent()) {
            return containerCopier(container.get(), type, shallow);
        }
        return findFieldsCopier(type, shallow);
    }

    /**
     * Creates objects from values; collections which hash their keys are copied by fields if hash codes of the copied
     * keys are not known at once.
     */
    private <T> ObjectCopier<T> valuesCopier(ValuesModel<T> model, Class<?> type, boolean shallow) {
        if (!model.hashesKeys()) {
            return new ValuesCopier<>(model, fieldPolicy, fieldValues, shallow);
        }
        return new HashValuesCopier<>(model, lazyFieldsCopier(type, shallow), shallow);
    }

    /**
     * Copier by fields created when first needed: making fields of JDK classes accessible needs opened packages.
     */
    @SuppressWarnings("unchecked")
    private <T> Supplier<TwoPhaseObjectCopier<T>> lazyFieldsCopier(Class<?> type, boolean shallow) {
        return new Lazy<>(() -> (TwoPhaseObjectCopier<T>) findFieldsCopier(type, shallow));
    }

    /**
     * Rebuilds containers which do not hash their keys, copies by fields and checks containers which hash them.
     */
    @SuppressWarnings("unchecked")
    private <T> ObjectCopier<T> containerCopier(ContainerModel<T> model, Class<?> type, boolean shallow) {
        if (!model.hashesKeys()) {
            return new ContainerCopier<>(model, shallow, modCounts);
        }
        return new HashContainerCopier<>(lazyFieldsCopier(type, shallow), model, shallow, modCounts);
    }

    /**
     * Creates an instance of object copier on the basis of annotation properties.
     *
     * @param annotation annotation
     * @return object copier
     */
    private ObjectCopier<?> createCopierFromAnnotation(TypeCopier annotation) {
        Class<? extends ObjectCopier<?>> copierClass = (Class) annotation.value();
        if (NullCopier.class.equals(copierClass)) {
            return ObjectCopier.NULL;
        }
        if (NoopCopier.class.equals(copierClass)) {
            return ObjectCopier.NOOP;
        }
        // the copier class belongs to the user and may be not public
        Reflection reflection = toolset.getReflection();
        Constructor<? extends ObjectCopier<?>> constructor =
            reflection.makeAccessible(reflection.getDeclaredConstructor(copierClass));
        return ClonerExceptionUtils.replaceException(() -> constructor.newInstance());
    }

    /**
     * Generates the copier of the fields declared by the type if copiers are generated.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private Optional<TwoPhaseObjectCopier<?>> generatedCopier(FieldsModel model, CopyPolicy<Field> policy,
        TwoPhaseObjectCopier<?> parent) {
        TwoPhaseObjectCopier withFields = FieldsCopier.withFields(parent);
        return generator.flatMap(copierGenerator -> (Optional) copierGenerator.generate(model, policy, withFields));
    }

    /**
     * Returns the copier by fields of the type: generated if copiers are generated and the copier of the type can be
     * generated, otherwise {@link FieldsCopier}.
     *
     * @param type object type
     * @param shallow shallow mode
     * @return copier instance
     */
    private TwoPhaseObjectCopier<?> findFieldsCopier(Class<?> type, boolean shallow) {
        TypeCache<TwoPhaseObjectCopier<?>> cache = shallow ? shallowFieldsCopiers : fieldsCopiers;
        TwoPhaseObjectCopier<?> copier = cache.getIfPresent(type);
        if (copier != null) {
            return copier;
        }
        // the copier of the super class first: the creation of the copier of the class only gets it
        Class<?> superType = type.getSuperclass();
        if (superType != null) {
            findFieldsCopier(superType, shallow);
        }
        return cache.get(type);
    }

    /**
     * Creates the copier by fields of the type with the copier of its super class, created before.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private TwoPhaseObjectCopier<?> createFieldsCopier(Class<?> type, boolean shallow) {
        Class<?> superType = type.getSuperclass();
        TwoPhaseObjectCopier<?> parent = superType != null ? findFieldsCopier(superType, shallow) : null;
        FieldsModel<?> model = new FieldsModel<>(type, toolset.getReflection(), toolset.getAllocatorFactory(),
            toolset.getFieldAdapterFactory());
        CopyPolicy<Field> policy = shallow ? CopyPolicy.compound(Arrays.asList(fieldPolicy, CopyPolicy.original()))
            : fieldPolicy;
        // values of immutable final types are copied as is, without asking the context
        CopyPolicy<Field> effective = field -> {
            CopyAction action = policy.getAction(field);
            return action == CopyAction.DEFAULT && sharesValues(field.getType()) ? CopyAction.ORIGINAL : action;
        };
        // values of fields and cleared primitive fields are written by the copier by fields
        boolean generatable = Arrays.stream(model.getFields()).noneMatch(field -> fieldValues.valueOf(field) != null
            || (field.getType().isPrimitive() && effective.getAction(field) == CopyAction.CLEAR));
        Optional<TwoPhaseObjectCopier<?>> generated = generatable ? generatedCopier(model, effective, parent)
            : Optional.empty();
        return generated.orElseGet(() -> new FieldsCopier<>(parent, model, effective, fieldValues, false));
    }

    /**
     * Copier by the copy constructor added by the build tools, if the class has it and the field policy copies all
     * fields of the class and its superclasses by default.
     */
    private Optional<ObjectCopier<?>> constructorCopier(Class<?> type) {
        if (!copyConstructors) {
            return Optional.empty();
        }
        Optional<? extends Constructor<?>> constructor = CopyConstructors.find(type);
        if (!constructor.isPresent() || !copiesAllFieldsByDefault(type)) {
            return Optional.empty();
        }
        Reflection reflection = toolset.getReflection();
        MethodHandle handle = ClonerExceptionUtils.replaceException(() -> MethodHandles.lookup()
            .unreflectConstructor(reflection.makeAccessible(constructor.get()))
            .asType(MethodType.methodType(Object.class, CopyConstructors.class, Object.class, CopyContext.class)));
        return Optional.of(new ConstructorCopier<>(handle));
    }

    private boolean copiesAllFieldsByDefault(Class<?> type) {
        for (Class<?> declaring = type; declaring != null; declaring = declaring.getSuperclass()) {
            for (Field field : declaring.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers())
                    && (fieldPolicy.getAction(field) != CopyAction.DEFAULT || fieldValues.valueOf(field) != null)) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public FieldAdapter fieldAdapter(Class<?> declaringClass, String field) {
        Field declared = ClonerExceptionUtils.replaceException(() -> declaringClass.getDeclaredField(field));
        return holeAdapters.get(declaringClass).computeIfAbsent(declared, key -> toolset.getFieldAdapterFactory().newAdapter(key)
            .orElseThrow(() -> new ClonerException(String.format("Cannot write field %s of a reference cycle: use a "
                + "toolset with Unsafe field access.", key))));
    }

}
