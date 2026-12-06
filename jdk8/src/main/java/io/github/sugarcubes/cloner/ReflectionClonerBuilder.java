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

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.function.Predicate;
import java.util.function.Supplier;

import io.github.sugarcubes.cloner.engine.AbstractCopyContext;
import io.github.sugarcubes.cloner.engine.AnnotatedFieldCopyPolicy;
import io.github.sugarcubes.cloner.engine.AnnotatedTypeCopyPolicy;
import io.github.sugarcubes.cloner.engine.ClonerImpl;
import io.github.sugarcubes.cloner.engine.ExactPolicy;
import io.github.sugarcubes.cloner.engine.FieldValues;
import io.github.sugarcubes.cloner.engine.ParallelCopyContext;
import io.github.sugarcubes.cloner.engine.PredicatePolicy;
import io.github.sugarcubes.cloner.engine.RecursiveCopyContext;
import io.github.sugarcubes.cloner.engine.ReflectionCopierProvider;
import io.github.sugarcubes.cloner.engine.SequentialCopyContext;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.ClassUtils;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;
import io.github.sugarcubes.cloner.util.Lazy;
import io.github.sugarcubes.cloner.util.TypeCache;

/**
 * Builder of cloners: what the clone gets for types, fields and objects, custom copiers, the mode and the toolset.
 *
 * <pre>{@code
 * Cloner cloner = Cloners.builder()
 *     // the clone uses the same executors
 *     .typeAction(Predicates.subclass(ExecutorService.class), CopyAction.ORIGINAL)
 *     // the clone gets null in the field
 *     .fieldAction(Task.class, "worker", CopyAction.CLEAR)
 *     // the clone gets a value of its own
 *     .fieldValue(Order.class, "id", () -> null)
 *     // this very object is shared
 *     .singleton(Settings.DEFAULT)
 *     // a custom copier of a type
 *     .copier(Money.class, (Money original, CopyContext context) -> context.register(new Money(original.amount())))
 *     .build();
 * }</pre>
 *
 * @author Maxim Butov
 */
@SuppressWarnings("checkstyle:MultipleStringLiterals")
public final class ReflectionClonerBuilder {

    private Toolset toolset;

    /**
     * Provider of the cloners which copy by default: no policies, actions, copiers, values of fields or shallow types,
     * the default toolset. Their copiers are the same, so they share this provider, which keeps the copiers in the
     * classes: a cloner built for one call copies as fast as one reused, and no class loader is kept by the cache.
     */
    private static final Lazy<ReflectionCopierProvider> DEFAULT_PROVIDER =
        new Lazy<>(ReflectionClonerBuilder::defaultProvider);

    /**
     * Cloning mode.
     */
    private CloningMode mode;

    /**
     * Traversal algorithm for sequential mode.
     */
    private TraversalAlgorithm traversalAlgorithm;

    /**
     * Executor service for parallel mode.
     */
    private ExecutorService executor;

    /**
     * Object copy policy.
     */
    private CopyPolicy<Object> objectPolicy;

    /**
     * Custom actions for objects.
     */
    private final IdentityHashMap<Object, CopyAction> objectActions = new IdentityHashMap<>();

    /**
     * Custom type copy policy.
     */
    private CopyPolicy<Class<?>> typePolicy;

    /**
     * Custom actions for types.
     */
    private final Map<Class<?>, CopyAction> typeActions = new LinkedHashMap<>();

    /**
     * Predicate actions for types.
     */
    private final Map<Predicate<Class<?>>, CopyAction> typePredicateActions = new LinkedHashMap<>();

    /**
     * Custom field copy policy.
     */
    private CopyPolicy<Field> fieldPolicy;

    /**
     * Custom actions for fields.
     */
    private final Map<Field, CopyAction> fieldActions = new LinkedHashMap<>();

    /**
     * Predicate actions for fields.
     */
    private final Map<Predicate<Field>, CopyAction> fieldPredicateActions = new LinkedHashMap<>();

    /**
     * Values of fields.
     */
    private final Map<Field, Supplier<?>> fieldValues = new LinkedHashMap<>();

    /**
     * Values of fields by predicates.
     */
    private final Map<Predicate<Field>, Supplier<?>> fieldPredicateValues = new LinkedHashMap<>();

    /**
     * Custom copiers for types.
     */
    private final Map<Class<?>, ObjectCopier<?>> copiers = new LinkedHashMap<>();

    /**
     * Predefined clones.
     */
    private final IdentityHashMap<Object, Object> clones = new IdentityHashMap<>();

    /**
     * Shallow-mode types.
     */
    private final Set<Class<?>> shallows = new HashSet<>();

    /**
     * Whether copiers by fields are generated.
     */
    private boolean generatedCopiers = true;

    /**
     * Whether copy constructors added by the build tools are used.
     */
    private boolean copyConstructors = true;

    /**
     * Whether clones share the constants of the classes of the copied objects.
     */
    private boolean sharedConstants = true;

    /**
     * Classes whose constants clones share.
     */
    private final List<Class<?>> constantClasses = new ArrayList<>();

    /**
     * Static fields whose values clones share.
     */
    private final List<Field> singletonFields = new ArrayList<>();

    /**
     * Creates a builder.
     */
    public ReflectionClonerBuilder() {
    }

    /**
     * Sets toolset.
     *
     * @param toolset toolset
     * @return same builder instance
     */
    public ReflectionClonerBuilder toolset(Toolset toolset) {
        this.toolset = check(toolset, this.toolset, "Toolset");
        return this;
    }

    /**
     * Sets cloning mode.
     *
     * @param mode cloning mode
     * @return same builder instance
     */
    public ReflectionClonerBuilder mode(CloningMode mode) {
        this.mode = check(mode, this.mode, "Mode");
        return this;
    }

    /**
     * Sets traversal algorithm for objects graph.
     *
     * @param traversalAlgorithm traversal algorithm
     * @return same builder instance
     */
    public ReflectionClonerBuilder traversalAlgorithm(TraversalAlgorithm traversalAlgorithm) {
        this.traversalAlgorithm = check(traversalAlgorithm, this.traversalAlgorithm, "Traversal algorithm");
        return this;
    }

    /**
     * Enables parallel mode with given executor service.
     *
     * @param executor executor service
     * @return same builder instance
     */
    public ReflectionClonerBuilder executor(ExecutorService executor) {
        this.executor = check(executor, this.executor, "Executor");
        return this;
    }

    /**
     * Sets object policy. Using object policy significantly slows down cloning process, thus,
     * type and field policies should be used if possible.
     *
     * @param objectPolicy object policy
     * @return same builder instance
     */
    public ReflectionClonerBuilder objectPolicy(CopyPolicy<Object> objectPolicy) {
        this.objectPolicy = check(objectPolicy, this.objectPolicy, "Object policy");
        return this;
    }

    /**
     * Registers action for object. Usage of object actions significantly slows down cloning process, thus,
     * type and field policies should be used if possible.
     *
     * @param original original object
     * @param action action
     * @return same builder instance
     */
    public ReflectionClonerBuilder objectAction(Object original, CopyAction action) {
        Checks.argNotNull(original, "Original");
        Checks.argNotNull(action, "Action");
        Checks.illegalArg(objectActions.containsKey(original), "Action for %s already set.", original);
        if (action != CopyAction.DEFAULT) {
            objectActions.put(original, action);
        }
        return this;
    }

    /**
     * Sets type copy policy.
     *
     * @param typePolicy type copy policy
     * @return same builder instance
     */
    public ReflectionClonerBuilder typePolicy(CopyPolicy<Class<?>> typePolicy) {
        this.typePolicy = check(typePolicy, this.typePolicy, "Type policy");
        return this;
    }

    /**
     * Registers action for type.
     *
     * @param type object type
     * @param action action
     * @return same builder instance
     */
    public ReflectionClonerBuilder typeAction(Class<?> type, CopyAction action) {
        Checks.argNotNull(type, "Type");
        Checks.argNotNull(action, "Action");
        Checks.illegalArg(typeActions.containsKey(type), "Action for %s already set.", type);
        if (action != CopyAction.DEFAULT) {
            typeActions.put(type, action);
            copiers.remove(type);
        }
        return this;
    }

    /**
     * Registers action for type.
     *
     * @param type object type name
     * @param action action
     * @return same builder instance
     */
    public ReflectionClonerBuilder typeAction(String type, CopyAction action) {
        Checks.argNotNull(type, "Type");
        Checks.argNotNull(action, "Action");
        return typeAction(ClassUtils.classForName(type), action);
    }

    /**
     * Registers action for type predicate.
     *
     * @param typePredicate type predicate
     * @param action action
     * @return same builder instance
     */
    public ReflectionClonerBuilder typeAction(Predicate<Class<?>> typePredicate, CopyAction action) {
        Checks.argNotNull(typePredicate, "Type predicate");
        Checks.argNotNull(action, "Action");
        if (action != CopyAction.DEFAULT) {
            typePredicateActions.put(typePredicate, action);
        }
        return this;
    }

    /**
     * Sets field copy policy.
     *
     * @param fieldPolicy type copy policy
     * @return same builder instance
     */
    public ReflectionClonerBuilder fieldPolicy(CopyPolicy<Field> fieldPolicy) {
        Checks.argNotNull(fieldPolicy, "Field policy");
        Checks.isNull(this.fieldPolicy, "Field policy already set.");
        this.fieldPolicy = fieldPolicy;
        return this;
    }

    /**
     * Registers action for field.
     *
     * @param field field
     * @param action action
     * @return same builder instance
     */
    public ReflectionClonerBuilder fieldAction(Field field, CopyAction action) {
        Checks.argNotNull(field, "Field");
        Checks.argNotNull(action, "Action");
        Checks.illegalArg(fieldActions.containsKey(field), "Action for %s already set.", field);
        if (action != CopyAction.DEFAULT) {
            fieldActions.put(field, action);
        }
        return this;
    }

    /**
     * Registers action for field.
     *
     * @param type object type
     * @param field declared field name
     * @param action action
     * @return same builder instance
     */
    public ReflectionClonerBuilder fieldAction(Class<?> type, String field, CopyAction action) {
        Checks.argNotNull(type, "Type");
        Checks.argNotNull(field, "Field");
        Checks.argNotNull(action, "Action");
        return fieldAction(ClonerExceptionUtils.replaceException(() -> type.getDeclaredField(field)), action);
    }

    /**
     * Registers action for field predicate.
     *
     * @param fieldPredicate field predicate
     * @param action action
     * @return same builder instance
     */
    public ReflectionClonerBuilder fieldAction(Predicate<Field> fieldPredicate, CopyAction action) {
        Checks.argNotNull(fieldPredicate, "Field predicate");
        Checks.argNotNull(action, "Action");
        if (action != CopyAction.DEFAULT) {
            fieldPredicateActions.put(fieldPredicate, action);
        }
        return this;
    }

    /**
     * Registers the value which clones get in the field instead of the copy of the original value. The supplier is
     * called for every clone, so mutable values are not shared, e.g. {@code fieldValue(field, ArrayList::new)}. A value
     * has priority over the actions and policies of the field; a primitive field takes a boxed value.
     *
     * @param field instance field
     * @param value supplier of the value
     * @return same builder instance
     */
    public ReflectionClonerBuilder fieldValue(Field field, Supplier<?> value) {
        Checks.argNotNull(field, "Field");
        Checks.argNotNull(value, "Value");
        Checks.illegalArg(Modifier.isStatic(field.getModifiers()), "Field %s is static.", field);
        Checks.illegalArg(fieldValues.containsKey(field), "Value of %s already set.", field);
        fieldValues.put(field, value);
        return this;
    }

    /**
     * Registers the value which clones get in the field, see {@link #fieldValue(Field, Supplier)}.
     *
     * @param type object type
     * @param field declared field name
     * @param value supplier of the value
     * @return same builder instance
     */
    public ReflectionClonerBuilder fieldValue(Class<?> type, String field, Supplier<?> value) {
        Checks.argNotNull(type, "Type");
        Checks.argNotNull(field, "Field");
        return fieldValue(ClonerExceptionUtils.replaceException(() -> type.getDeclaredField(field)), value);
    }

    /**
     * Registers the value which clones get in the fields matching the predicate, see
     * {@link #fieldValue(Field, Supplier)}. Values of single fields have priority over values of predicates, the
     * predicates are tried in the order of registration.
     *
     * @param fieldPredicate field predicate
     * @param value supplier of the value
     * @return same builder instance
     */
    public ReflectionClonerBuilder fieldValue(Predicate<Field> fieldPredicate, Supplier<?> value) {
        Checks.argNotNull(fieldPredicate, "Field predicate");
        Checks.argNotNull(value, "Value");
        fieldPredicateValues.put(fieldPredicate, value);
        return this;
    }

    /**
     * Registers set of copiers.
     *
     * @param copiers copiers
     * @return same builder instance
     */
    public ReflectionClonerBuilder copiers(Map<Class<?>, ObjectCopier<?>> copiers) {
        copiers.forEach(this::copier);
        return this;
    }

    /**
     * Registers copier for type.
     *
     * @param type object type
     * @param copier copier
     * @return same builder instance
     */
    public ReflectionClonerBuilder copier(Class<?> type, ObjectCopier<?> copier) {
        Checks.argNotNull(type, "Type");
        Checks.argNotNull(copier, "Copier");
        Checks.illegalArg(copiers.containsKey(type), "Copier for %s already set.", type);
        copiers.put(type, copier);
        return this;
    }

    /**
     * Registers clone for the object.
     *
     * @param original original object
     * @param clone clone
     * @return same builder instance
     */
    public ReflectionClonerBuilder clone(Object original, Object clone) {
        Checks.argNotNull(original, "Original");
        Checks.argNotNull(clone, "Clone");
        Checks.illegalArg(clones.get(original) != null, "Clone for %s already set.", original);
        clones.put(original, clone);
        return this;
    }

    /**
     * Registers singleton, i.e. the object which must be only copied by reference.
     *
     * @param singleton singleton
     * @return same builder instance
     */
    public ReflectionClonerBuilder singleton(Object singleton) {
        Checks.argNotNull(singleton, "Singleton");
        Checks.illegalArg(clones.get(singleton) != null, "Singleton %s already registered.", singleton);
        clones.put(singleton, singleton);
        return this;
    }

    /**
     * Registers the value of a static field as a singleton, e.g. a private constant of a library class: clones
     * reference the value, not a copy. The field is read by the toolset when the cloner is built, so a field which
     * is not final gives its value at that moment.
     *
     * @param type class declaring the field
     * @param staticField name of the static field
     * @return same builder instance
     * @throws ClonerException if the class has no such field
     */
    public ReflectionClonerBuilder singleton(Class<?> type, String staticField) {
        Checks.argNotNull(type, "Type");
        Checks.argNotNull(staticField, "Field name");
        Field field = ClonerExceptionUtils.replaceException(() -> type.getDeclaredField(staticField));
        Checks.illegalArg(!Modifier.isStatic(field.getModifiers()), "Field %s is not static.", field);
        singletonFields.add(field);
        return this;
    }

    /**
     * Registers the constants of the classes as singletons, e.g. of a class which only holds constants, whose
     * instances are never copied. The constants of a class are the values of its {@code static final} reference
     * fields and of its superclasses, chosen as in {@link #sharedConstants(boolean)}; for a class of the JDK, of the
     * class itself. They are read when the cloner is built.
     *
     * @param types classes
     * @return same builder instance
     */
    public ReflectionClonerBuilder constants(Class<?>... types) {
        for (Class<?> type : types) {
            Checks.argNotNull(type, "Type");
            constantClasses.add(type);
        }
        return this;
    }

    /**
     * Enables or disables sharing the constants of classes (enabled by default). A class often keeps the default value
     * of a field in a {@code static final} field and compares the field with it by identity. Before the first object
     * of a class is copied in a call of the cloner, the constants of the class and its superclasses become
     * singletons: every reference to them in the graph references the original. A constant met before the first
     * object of its class is copied as usual, and so are references to it later.
     *
     * <p>The constants are the values of the {@code static final} reference fields, except values shared anyway
     * (immutable values, enums, empty arrays, loggers, ...), values whose copying is configured (an action of the type
     * or of the object, a copier of the type, a predefined clone) and collections which may change; the elements of
     * arrays and of the immutable collections of the JDK ({@code List.of()}, ...) are constants too. Classes of the JDK
     * are skipped, see {@link #constants(Class[])}.</p>
     *
     * @param enabled whether clones share the constants of classes
     * @return same builder instance
     */
    public ReflectionClonerBuilder sharedConstants(boolean enabled) {
        this.sharedConstants = enabled;
        return this;
    }

    /**
     * Enables or disables generated copiers. A class copied by its fields gets a generated copier when it is copied
     * for the first time: a class with the private access of the copied class, which reads all fields and writes
     * non-final ones directly, bypassing the field access of the toolset; final fields are written by the toolset.
     * Generated classes are shared by cloners with the same field policies. Needs the ClassFile API (JDK 24+) or ASM on
     * the classpath; classes which cannot get a generated copier (e.g. JDK classes, whose class loader does not see the
     * cloner) are copied as usual. Enabled by default.
     *
     * @param enabled whether copiers are generated
     * @return same builder instance
     */
    public ReflectionClonerBuilder generatedCopiers(boolean enabled) {
        this.generatedCopiers = enabled;
        return this;
    }

    /**
     * Enables or disables copy constructors which the build tools of the cloner add to classes (enabled by default).
     * A class is cloned by its copy constructor if it has one and the field policy copies all its fields by default.
     *
     * @param enabled whether copy constructors are used
     * @return same builder instance
     */
    public ReflectionClonerBuilder copyConstructors(boolean enabled) {
        this.copyConstructors = enabled;
        return this;
    }

    /**
     * Predefined clones with the singletons read from static fields and the constants of the named classes; a
     * predefined clone has priority over a constant.
     */
    private IdentityHashMap<Object, Object> predefinedClones(ReflectionCopierProvider provider) {
        IdentityHashMap<Object, Object> result = new IdentityHashMap<>(this.clones);
        for (Field field : singletonFields) {
            Object value = provider.staticValue(field);
            Checks.illegalArg(value == null, "Field %s is null.", field);
            Object clone = result.putIfAbsent(value, value);
            Checks.illegalArg(clone != null && clone != value, "Clone for %s already set.", value);
        }
        for (Class<?> type : constantClasses) {
            for (Object constant : provider.constantsOfNamed(type)) {
                result.putIfAbsent(constant, constant);
            }
        }
        return result;
    }

    /**
     * Values of fields: of single fields, then of predicates.
     */
    private FieldValues fieldValues() {
        if (fieldValues.isEmpty() && fieldPredicateValues.isEmpty()) {
            return FieldValues.NONE;
        }
        Map<Field, Supplier<?>> values = new HashMap<>(fieldValues);
        Map<Predicate<Field>, Supplier<?>> predicateValues = new LinkedHashMap<>(fieldPredicateValues);
        return field -> {
            Supplier<?> value = values.get(field);
            if (value == null) {
                value = predicateValues.entrySet().stream()
                    .filter(entry -> !Modifier.isStatic(field.getModifiers()) && entry.getKey().test(field))
                    .map(Map.Entry::getValue)
                    .findFirst()
                    .orElse(null);
            }
            return value;
        };
    }

    /**
     * Registers type to be copied in shallow mode, i.e. field values won't be cloned.
     *
     * @param type type
     * @return same builder instance
     */
    public ReflectionClonerBuilder shallow(Class<?> type) {
        Checks.argNotNull(type, "Type");
        Checks.illegalArg(typeActions.containsKey(type), "Action for %s already set.", type);
        Checks.illegalArg(copiers.containsKey(type), "Copier for %s already set.", type);
        Checks.illegalArg(shallows.contains(type), "Shallow mode already enabled for %s.", type);
        copiers.remove(type);
        shallows.add(type);
        return this;
    }

    /**
     * Checks new value to be not null and old value to be null.
     *
     * @param <T> argument type
     * @param value new value
     * @param oldValue old value
     * @param arg argument name
     * @return new value
     */
    private static <T> T check(T value, T oldValue, String arg) {
        Checks.argNotNull(value, arg);
        Checks.isNull(oldValue, "%s already set.", arg);
        return value;
    }

    /**
     * Returns value if it is not null or creates with factory.
     *
     * @param <T> value type
     * @param value value
     * @param factory default value factory
     * @return value if it is not null or factory call result
     */
    private static <T> T createIfNull(T value, Supplier<T> factory) {
        return value != null ? value : factory.get();
    }

    /**
     * Creates compound policy.
     *
     * @param <I> input object type
     * @param policy custom policy
     * @param exactMap map (object, copy action)
     * @param predicateMap map (predicate, copy action)
     * @param fallbackPolicy fallback policy
     * @return compound policy
     */
    private static <I> CopyPolicy<I> compound(CopyPolicy<I> policy, Map<I, CopyAction> exactMap,
        Map<Predicate<I>, CopyAction> predicateMap, CopyPolicy<I> fallbackPolicy) {
        List<CopyPolicy<I>> policies = new ArrayList<>();
        if (policy != null) {
            policies.add(policy);
        }
        if (!exactMap.isEmpty()) {
            policies.add(new ExactPolicy<>(exactMap));
        }
        if (!predicateMap.isEmpty()) {
            policies.add(new PredicatePolicy<>(predicateMap));
        }
        if (fallbackPolicy != null) {
            policies.add(fallbackPolicy);
        }
        return CopyPolicy.compound(policies);
    }

    /**
     * Tells whether the cloner copies by default, so it shares the copiers of {@link #DEFAULT_PROVIDER}: the mode,
     * the executor and the predefined clones do not change the copiers.
     */
    private boolean copiesByDefault(Toolset toolset) {
        return toolset == Toolsets.defaults() && generatedCopiers && copyConstructors && sharedConstants
            && hasNoPolicies() && hasNoCopiers();
    }

    private boolean hasNoPolicies() {
        return objectPolicy == null && objectActions.isEmpty() && typePolicy == null && typeActions.isEmpty()
            && typePredicateActions.isEmpty() && fieldPolicy == null && fieldActions.isEmpty();
    }

    private boolean hasNoCopiers() {
        return fieldPredicateActions.isEmpty() && fieldValues.isEmpty() && fieldPredicateValues.isEmpty()
            && copiers.isEmpty() && shallows.isEmpty();
    }

    private static ReflectionCopierProvider defaultProvider() {
        return ReflectionCopierProvider.builder(Toolsets.defaults())
            .policies(null,
                compound(null, Collections.emptyMap(), Collections.emptyMap(), new AnnotatedTypeCopyPolicy()),
                compound(null, Collections.emptyMap(), Collections.emptyMap(), new AnnotatedFieldCopyPolicy()))
            .caches(TypeCache.Kind.CLASS)
            .build();
    }

    /**
     * Returns the provider of copiers: the shared one if the cloner copies by default.
     */
    private ReflectionCopierProvider provider() {
        Toolset toolset = this.toolset != null ? this.toolset : Toolsets.defaults();
        if (copiesByDefault(toolset)) {
            return DEFAULT_PROVIDER.get();
        }
        CopyPolicy<Object> objectPolicy = this.objectPolicy != null || !objectActions.isEmpty()
            ? compound(this.objectPolicy, objectActions, Collections.emptyMap(), null)
            : null;
        CopyPolicy<Class<?>> typePolicy =
            compound(this.typePolicy, typeActions, typePredicateActions, new AnnotatedTypeCopyPolicy());
        CopyPolicy<Field> fieldPolicy =
            compound(this.fieldPolicy, fieldActions, fieldPredicateActions, new AnnotatedFieldCopyPolicy());
        return ReflectionCopierProvider.builder(toolset)
            .policies(objectPolicy, typePolicy, fieldPolicy)
            .fieldValues(fieldValues())
            .copiers(copiers)
            .shallows(shallows)
            .generatedCopiers(generatedCopiers)
            .copyConstructors(copyConstructors)
            .sharedConstants(sharedConstants)
            .build();
    }

    /**
     * Creates an instance of the cloner on the basis of the configuration.
     *
     * @return cloner
     */
    public Cloner build() {
        ReflectionCopierProvider provider = provider();
        IdentityHashMap<Object, Object> clones = predefinedClones(provider);

        Supplier<? extends AbstractCopyContext> contextSupplier;
        // an executor without a mode means the parallel mode
        CloningMode mode = this.mode != null ? this.mode
            : this.executor != null ? CloningMode.PARALLEL : CloningMode.SEQUENTIAL;
        switch (mode) {
            case RECURSIVE:
                Checks.isNull(this.traversalAlgorithm, "Traversal algorithm must be null for recursive mode.");
                Checks.isNull(this.executor, "Executor must be null for recursive mode.");
                contextSupplier = () -> new RecursiveCopyContext(provider, clones);
                break;
            case SEQUENTIAL:
                Checks.isNull(this.executor, "Executor must be null for sequential mode.");
                TraversalAlgorithm traversalAlgorithm = this.traversalAlgorithm != null ? this.traversalAlgorithm : TraversalAlgorithm.DEPTH_FIRST;
                contextSupplier = () -> new SequentialCopyContext(provider, clones, traversalAlgorithm);
                break;
            case PARALLEL:
                Checks.isNull(this.traversalAlgorithm, "Traversal algorithm must be null for parallel mode.");
                ExecutorService executor = createIfNull(this.executor, ForkJoinPool::commonPool);
                contextSupplier = () -> new ParallelCopyContext(provider, clones, executor);
                break;
            default:
                throw Checks.mustNotHappen();
        }
        return new ClonerImpl(provider, contextSupplier);
    }

}
