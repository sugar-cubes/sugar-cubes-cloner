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
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.function.Predicate;
import java.util.function.Supplier;

import io.github.sugarcubes.cloner.engine.ClonerAssembly;
import io.github.sugarcubes.cloner.engine.CopyPolicies;
import io.github.sugarcubes.cloner.engine.EnumSettings;
import io.github.sugarcubes.cloner.engine.FieldValues;
import io.github.sugarcubes.cloner.engine.ReflectionCopierProvider;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;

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
 * <p>The constants of enums are always shared, as primitive values are. A setting of one enum or of its constant which
 * says something else fails with {@link IllegalArgumentException}; the policies and the predicates of types and objects
 * and the annotations of types have no effect on enums. The settings of fields apply to the fields which hold constants
 * of enums as to any other.</p>
 *
 * @author Maxim Butov
 */
@SuppressWarnings("checkstyle:MultipleStringLiterals")
public final class ReflectionClonerBuilder {

    private Toolset toolset;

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
     * Custom actions for the classes of the names, see {@link #typeAction(String, CopyAction)}.
     */
    private final Map<String, CopyAction> typeNameActions = new LinkedHashMap<>();

    /**
     * What is set for a type: an action, a copier or the shallow mode. A type gets one of them, whatever the order of
     * the calls. Classes of one name from different class loaders are different types.
     */
    private final Map<Class<?>, String> typeSettings = new HashMap<>();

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
        this.toolset = check(toolset, this.toolset, "toolset");
        return this;
    }

    /**
     * Sets cloning mode.
     *
     * @param mode cloning mode
     * @return same builder instance
     */
    public ReflectionClonerBuilder mode(CloningMode mode) {
        this.mode = check(mode, this.mode, "mode");
        return this;
    }

    /**
     * Sets traversal algorithm for objects graph.
     *
     * @param traversalAlgorithm traversal algorithm
     * @return same builder instance
     */
    public ReflectionClonerBuilder traversalAlgorithm(TraversalAlgorithm traversalAlgorithm) {
        this.traversalAlgorithm = check(traversalAlgorithm, this.traversalAlgorithm, "traversalAlgorithm");
        return this;
    }

    /**
     * Enables parallel mode with given executor service. The parallel mode is experimental, see {@link CloningMode#PARALLEL}.
     *
     * @param executor executor service
     * @return same builder instance
     */
    public ReflectionClonerBuilder executor(ExecutorService executor) {
        this.executor = check(executor, this.executor, "executor");
        return this;
    }

    /**
     * Sets object policy. Using object policy significantly slows down cloning process, thus,
     * type and field policies should be used if possible. The policy is not asked about the constants of enums.
     *
     * @param objectPolicy object policy
     * @return same builder instance
     */
    public ReflectionClonerBuilder objectPolicy(CopyPolicy<Object> objectPolicy) {
        this.objectPolicy = check(objectPolicy, this.objectPolicy, "objectPolicy");
        return this;
    }

    /**
     * Registers action for object. It has priority over the settings of the type of the object. Usage of object
     * actions significantly slows down cloning process, thus, type and field policies should be used if possible.
     *
     * @param original original object
     * @param action action
     * @return same builder instance
     * @throws IllegalArgumentException if an action or a clone is set for the object already, or if the object is a
     *     constant of an enum and the action is {@link CopyAction#CLEAR}
     */
    public ReflectionClonerBuilder objectAction(Object original, CopyAction action) {
        Checks.argNotNull(original, "original");
        Checks.argNotNull(action, "action");
        Checks.illegalArg(objectActions.containsKey(original), "Action for %s already set.", original);
        Checks.illegalArg(clones.containsKey(original), "Clone for %s already set.", original);
        if (original instanceof Enum) {
            EnumSettings.check(original.getClass(), action);
        }
        objectActions.put(original, action);
        return this;
    }

    /**
     * Sets type copy policy. The policy is not asked about enums.
     *
     * @param typePolicy type copy policy
     * @return same builder instance
     */
    public ReflectionClonerBuilder typePolicy(CopyPolicy<Class<?>> typePolicy) {
        this.typePolicy = check(typePolicy, this.typePolicy, "typePolicy");
        return this;
    }

    /**
     * Registers action for type. A type gets one of an action, a copier ({@link #copier(Class, ObjectCopier)}) and the
     * shallow mode ({@link #shallow(Class)}), whatever the order of the calls.
     *
     * @param type object type
     * @param action action
     * @return same builder instance
     * @throws IllegalArgumentException if an action, a copier or the shallow mode is set for the type already, or if
     *     the type is an enum and the action is {@link CopyAction#CLEAR}
     */
    public ReflectionClonerBuilder typeAction(Class<?> type, CopyAction action) {
        Checks.argNotNull(type, "type");
        Checks.argNotNull(action, "action");
        EnumSettings.check(type, action);
        set(type, "an action");
        typeActions.put(type, action);
        return this;
    }

    /**
     * Registers action for the class of the name, in any class loader, not for its subclasses. The class need not be
     * present, e.g. a class of an optional dependency: then the action never applies. {@link CopyAction#CLEAR} for the
     * name of an enum fails when the cloner meets the enum.
     *
     * @param type binary name of the class, as {@link Class#getName()} returns it
     * @param action action
     * @return same builder instance
     */
    public ReflectionClonerBuilder typeAction(String type, CopyAction action) {
        Checks.argNotNull(type, "type");
        Checks.argNotNull(action, "action");
        Checks.illegalArg(typeNameActions.containsKey(type), "Action for %s already set.", type);
        typeSettings.forEach((known, setting) ->
            Checks.illegalArg(known.getName().equals(type), "%s already has %s.", type, setting));
        typeNameActions.put(type, action);
        return this;
    }

    /**
     * Registers action for type predicate. The action {@link CopyAction#DEFAULT} has no effect: the other settings of the
     * type decide. The predicate is not asked about enums.
     *
     * @param typePredicate type predicate
     * @param action action
     * @return same builder instance
     */
    public ReflectionClonerBuilder typeAction(Predicate<Class<?>> typePredicate, CopyAction action) {
        Checks.argNotNull(typePredicate, "typePredicate");
        Checks.argNotNull(action, "action");
        if (action != CopyAction.DEFAULT) {
            typePredicateActions.put(typePredicate, action);
        }
        return this;
    }

    /**
     * Sets field copy policy. The policy is not asked about the fields declared by classes of the JDK, only
     * {@link #fieldAction(Field, CopyAction)} applies to them.
     *
     * @param fieldPolicy type copy policy
     * @return same builder instance
     */
    public ReflectionClonerBuilder fieldPolicy(CopyPolicy<Field> fieldPolicy) {
        Checks.argNotNull(fieldPolicy, "fieldPolicy");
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
        Checks.argNotNull(field, "field");
        Checks.argNotNull(action, "action");
        Checks.illegalArg(fieldActions.containsKey(field), "Action for %s already set.", field);
        fieldActions.put(field, action);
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
        Checks.argNotNull(type, "type");
        Checks.argNotNull(field, "field");
        Checks.argNotNull(action, "action");
        return fieldAction(ClonerExceptionUtils.replaceException(() -> type.getDeclaredField(field)), action);
    }

    /**
     * Registers action for field predicate. The predicate is not asked about the fields declared by classes of the
     * JDK, only {@link #fieldAction(Field, CopyAction)} applies to them. The action {@link CopyAction#DEFAULT} has no
     * effect: the other settings of the field decide.
     *
     * @param fieldPredicate field predicate
     * @param action action
     * @return same builder instance
     */
    public ReflectionClonerBuilder fieldAction(Predicate<Field> fieldPredicate, CopyAction action) {
        Checks.argNotNull(fieldPredicate, "fieldPredicate");
        Checks.argNotNull(action, "action");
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
        Checks.argNotNull(field, "field");
        Checks.argNotNull(value, "value");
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
        Checks.argNotNull(type, "type");
        Checks.argNotNull(field, "field");
        return fieldValue(ClonerExceptionUtils.replaceException(() -> type.getDeclaredField(field)), value);
    }

    /**
     * Registers the value which clones get in the fields matching the predicate, see
     * {@link #fieldValue(Field, Supplier)}. Values of single fields have priority over values of predicates, the
     * predicates are tried in the order of registration. They are not asked about the fields declared by classes of
     * the JDK.
     *
     * @param fieldPredicate field predicate
     * @param value supplier of the value
     * @return same builder instance
     */
    public ReflectionClonerBuilder fieldValue(Predicate<Field> fieldPredicate, Supplier<?> value) {
        Checks.argNotNull(fieldPredicate, "fieldPredicate");
        Checks.argNotNull(value, "value");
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
     * Registers copier for type. A type gets one of an action ({@link #typeAction(Class, CopyAction)}), a copier and
     * the shallow mode ({@link #shallow(Class)}), whatever the order of the calls.
     *
     * @param type object type
     * @param copier copier
     * @return same builder instance
     * @throws IllegalArgumentException if an action, a copier or the shallow mode is set for the type already, or if
     *     the type is an enum
     */
    public ReflectionClonerBuilder copier(Class<?> type, ObjectCopier<?> copier) {
        Checks.argNotNull(type, "type");
        Checks.argNotNull(copier, "copier");
        EnumSettings.check(type, "a copier");
        set(type, "a copier");
        copiers.put(type, copier);
        return this;
    }

    /**
     * Registers clone for the object. It has priority over the settings of the type of the object: the clone is used
     * also for an object of a type which is shared or cleared, such as a string. The clone must not occur in the copied
     * graph itself: a map with both as keys, or a set, would get two equal keys or lose one.
     *
     * @param original original object
     * @param clone clone
     * @return same builder instance
     * @throws IllegalArgumentException if a clone or an action is set for the object already, or if the object is a
     *     constant of an enum and the clone is another object
     */
    public ReflectionClonerBuilder clone(Object original, Object clone) {
        Checks.argNotNull(original, "original");
        Checks.argNotNull(clone, "clone");
        Checks.illegalArg(clones.get(original) != null, "Clone for %s already set.", original);
        Checks.illegalArg(objectActions.containsKey(original), "Action for %s already set.", original);
        if (original instanceof Enum && clone != original) {
            EnumSettings.check(original.getClass(), "a clone of a constant");
        }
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
        Checks.argNotNull(singleton, "singleton");
        Checks.illegalArg(clones.get(singleton) != null, "Singleton %s already registered.", singleton);
        Checks.illegalArg(objectActions.containsKey(singleton), "Action for %s already set.", singleton);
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
        Checks.argNotNull(type, "type");
        Checks.argNotNull(staticField, "staticField");
        Field field = ClonerExceptionUtils.replaceException(() -> type.getDeclaredField(staticField));
        Checks.illegalArg(!Modifier.isStatic(field.getModifiers()), "Field %s is not static.", field);
        singletonFields.add(field);
        return this;
    }

    /**
     * Registers the constants of the classes as singletons, e.g. of a class which only holds constants, whose
     * instances are never copied, or of an outer class whose private constants its nested classes use. The constants
     * of a class are the values of its {@code static final} reference fields and of its superclasses, chosen as in
     * {@link #sharedConstants(boolean)}. They are read when the cloner is built.
     *
     * @param types classes
     * @return same builder instance
     */
    public ReflectionClonerBuilder constants(Class<?>... types) {
        Checks.elementsNotNull(types, "types");
        for (Class<?> type : types) {
            constantClasses.add(type);
        }
        return this;
    }

    /**
     * Enables or disables sharing the constants of classes (enabled by default). A class often keeps the default value
     * of a field in a {@code static final} field and compares the field with it by identity. Before the first object
     * of a class is copied in a call of the cloner, the constants of the class and its superclasses become
     * singletons: every reference to them in the graph references the original. A constant met before the first
     * object of its class is copied as usual, and so are references to it later. The object given to {@code clone()} is
     * copied too, unless its class is of the JDK.
     *
     * <p>The constants are the values of the {@code static final} reference fields, except values shared anyway
     * (immutable values, enums, empty arrays, loggers, ...), values whose copying is configured (an action of the type
     * or of the object, a copier of the type, a predefined clone) and collections which may change; the elements of
     * arrays and of the immutable collections of the JDK ({@code List.of()}, ...) are constants too.</p>
     *
     * <p>The constants of the classes of the JDK are shared in the same way, and whatever this setting says: they are
     * sentinels and canonical instances which the JDK compares by identity ({@code TreeSet.PRESENT},
     * {@code Proxy.NO_PROXY}), a copy of one breaks the clone.</p>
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
     * non-final ones directly, bypassing the field access of the toolset; final fields are written by method handles or
     * by the toolset, depending on the JDK.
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
     * Registers type to be copied in shallow mode, i.e. field values won't be cloned; for an array type, the array is
     * copied and its elements are not. A type gets one of an action
     * ({@link #typeAction(Class, CopyAction)}), a copier ({@link #copier(Class, ObjectCopier)}) and the shallow mode,
     * whatever the order of the calls.
     *
     * @param type type
     * @return same builder instance
     * @throws IllegalArgumentException if an action, a copier or the shallow mode is set for the type already, or if
     *     the type is an enum
     */
    public ReflectionClonerBuilder shallow(Class<?> type) {
        Checks.argNotNull(type, "type");
        EnumSettings.check(type, "the shallow mode");
        set(type, "the shallow mode");
        shallows.add(type);
        return this;
    }

    /**
     * Remembers what is set for the type: an action, a copier or the shallow mode.
     *
     * @throws IllegalArgumentException if something is set for the type already
     */
    private void set(Class<?> type, String setting) {
        Checks.illegalArg(typeSettings.containsKey(type), "%s already has %s: a type gets one of an action, a copier "
            + "and the shallow mode.", type, typeSettings.get(type));
        Checks.illegalArg(typeNameActions.containsKey(type.getName()), "%s already has an action by its name.", type);
        typeSettings.put(type, setting);
    }

    /**
     * Checks new value to be not null and old value to be null.
     *
     * @param <T> argument type
     * @param value new value
     * @param oldValue old value
     * @param arg name of the parameter, also of the method which sets it
     * @return new value
     */
    private static <T> T check(T value, T oldValue, String arg) {
        Checks.argNotNull(value, arg);
        Checks.isNull(oldValue, "'%s' is already set.", arg);
        return value;
    }

    /**
     * Tells whether the cloner copies by default, so it shares the copiers of the default provider: the mode, the
     * executor and the predefined clones do not change the copiers.
     */
    private boolean copiesByDefault() {
        return (toolset == null || Toolsets.isDefault(toolset)) && generatedCopiers && copyConstructors
            && sharedConstants && hasNoPolicies() && hasNoCopiers();
    }

    private boolean hasNoPolicies() {
        return objectPolicy == null && objectActions.isEmpty() && typePolicy == null && typeActions.isEmpty()
            && typeNameActions.isEmpty() && typePredicateActions.isEmpty() && fieldPolicy == null
            && fieldActions.isEmpty();
    }

    private boolean hasNoCopiers() {
        return fieldPredicateActions.isEmpty() && fieldValues.isEmpty() && fieldPredicateValues.isEmpty()
            && copiers.isEmpty() && shallows.isEmpty();
    }

    /**
     * Returns the provider of copiers: the shared one if the cloner copies by default.
     */
    private ReflectionCopierProvider provider(Toolset toolset) {
        return copiesByDefault() ? ClonerAssembly.defaultProvider() : providerBuilder(toolset).build();
    }

    private ReflectionCopierProvider.Builder providerBuilder(Toolset toolset) {
        return ReflectionCopierProvider.builder(toolset)
            .policies(EnumSettings.ofObjects(CopyPolicies.objectPolicy(objectPolicy, objectActions)),
                EnumSettings.ofTypes(typeNameActions,
                    CopyPolicies.typePolicy(typePolicy, typeActions, typeNameActions, typePredicateActions)),
                CopyPolicies.fieldPolicy(fieldPolicy, fieldActions, fieldPredicateActions))
            .fieldValues(FieldValues.of(fieldValues, fieldPredicateValues))
            .copiers(copiers)
            .shallows(shallows)
            .generatedCopiers(generatedCopiers)
            .copyConstructors(copyConstructors)
            .sharedConstants(sharedConstants);
    }

    /**
     * Creates an instance of the cloner on the basis of the configuration.
     *
     * @return cloner
     */
    public Cloner build() {
        Toolset toolset = this.toolset != null ? this.toolset : Toolsets.defaults();
        ReflectionCopierProvider provider = provider(toolset);
        // an executor without a mode means the parallel mode
        CloningMode mode = this.mode != null ? this.mode
            : this.executor != null ? CloningMode.PARALLEL : CloningMode.SEQUENTIAL;
        IdentityHashMap<Object, Object> predefined =
            ClonerAssembly.predefinedClones(provider, clones, singletonFields, constantClasses);
        return ClonerAssembly.cloner(
            ClonerAssembly.withPredefined(provider, () -> providerBuilder(toolset), predefined),
            predefined, mode, traversalAlgorithm, executor);
    }

}
