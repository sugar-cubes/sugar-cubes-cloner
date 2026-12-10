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

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Predicate;

import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.Copyable;
import io.github.sugarcubes.cloner.NoopCopier;
import io.github.sugarcubes.cloner.NullCopier;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.Toolset;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;
import io.github.sugarcubes.cloner.TypeCopier;
import io.github.sugarcubes.cloner.UncopyableObjectException;
import io.github.sugarcubes.cloner.platform.JdkPlatform;
import io.github.sugarcubes.cloner.platform.TypeKinds;
import io.github.sugarcubes.cloner.spi.Reflection;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;

/**
 * Copiers of the types chosen by the kinds of the types, after the type policy and the predefined copiers: shared
 * instances, arrays, annotated types, {@link Copyable} objects, types of the JDK and of other JVM languages, the
 * models of the other types.
 *
 * @author Maxim Butov
 */
final class TypeCopiers {

    private final Toolset toolset;

    private final CopyPolicy<Class<?>> typePolicy;

    /**
     * Shallow mode types.
     */
    private final Set<Class<?>> shallows;

    private final ModelCopiers models;

    /**
     * Tells whether the copier of an object of the type is chosen per object: by an object policy or by a predefined
     * clone.
     */
    private final Predicate<Class<?>> chosenPerObject;

    /**
     * Creates the copiers.
     *
     * @param toolset low-level tools
     * @param typePolicy type policy
     * @param shallows shallow-mode types, copied: later changes of the set do not change the copiers
     * @param models copiers by the models of the types
     * @param chosenPerObject tells whether the copier of an object of the type is chosen per object
     */
    TypeCopiers(Toolset toolset, CopyPolicy<Class<?>> typePolicy, Set<Class<?>> shallows, ModelCopiers models,
        Predicate<Class<?>> chosenPerObject) {
        this.chosenPerObject = chosenPerObject;
        this.toolset = toolset;
        this.typePolicy = typePolicy;
        this.shallows = new HashSet<>(shallows);
        this.models = models;
    }

    /**
     * Creates the copier of the type.
     *
     * @param type type
     * @return copier
     * @throws UncopyableObjectException if the instances of the type cannot be copied
     */
    ObjectCopier<?> find(Class<?> type) {
        if (sharesInstances(type)) {
            return ObjectCopier.NOOP;
        }
        if (type.isArray()) {
            return new EmptyArraySharingCopier(arrayCopier(type));
        }
        TypeCopier annotation = type.getDeclaredAnnotation(TypeCopier.class);
        if (annotation != null) {
            return annotationCopier(annotation);
        }
        if (Copyable.class.isAssignableFrom(type)) {
            return ObjectCopier.COPYABLE;
        }
        if (isSharedLibraryType(type)) {
            return ObjectCopier.NOOP;
        }
        boolean shallow = shallows.contains(type);
        if (JdkPlatform.current().typeKinds().isHidden(type)) {
            return models.hidden(type, shallow);
        }
        ObjectCopier<?> jdkCopier = jdkCopier(type);
        return jdkCopier != null ? jdkCopier : withJdkState(type, models.find(type, shallow));
    }

    /**
     * Copiers of the JDK types whose state is not all in their fields: the clone of a throwable whose stack trace may
     * be hidden from reflection gets it explicitly, a read-write lock is checked not to be held.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ObjectCopier<?> withJdkState(Class<?> type, ObjectCopier<?> copier) {
        if (!(copier instanceof TwoPhaseObjectCopier)) {
            return copier;
        }
        if (Throwable.class.isAssignableFrom(type) && JdkPlatform.current().lowLevelAccess().hidesStackTraces()) {
            return new StackTraceCopier<>((TwoPhaseObjectCopier) copier);
        }
        if (ReentrantReadWriteLock.class.isAssignableFrom(type)) {
            return new ReadWriteLockCopier<>((TwoPhaseObjectCopier) copier);
        }
        return copier;
    }

    /**
     * Tells whether instances of the type are shared by default, without creating any copier: enums, types annotated
     * with {@link NoopCopier}, Kotlin and Scala singletons, meta classes of Groovy, objects of the cloner, loggers,
     * hidden classes without state, immutable objects and objects of the running JVM unless the type is copied in
     * shallow mode. The same order as in {@link #find(Class)}.
     *
     * @param type type
     * @return {@code true} if the copier of the type is {@link ObjectCopier#NOOP}
     */
    boolean sharesInstances(Class<?> type) {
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
        TypeKinds kinds = JdkPlatform.current().typeKinds();
        // instances of hidden classes without state (e.g. lambdas capturing nothing) are shared
        return (kinds.isHidden(type) && !LambdaValuesModel.hasState(type))
            || (!shallows.contains(type) && (kinds.isImmutable(type) || kinds.isRuntime(type)));
    }

    /**
     * Tells whether the copying of the type is configured by the annotation {@link TypeCopier} of the type or by the
     * shallow mode: its instances are not constants of classes.
     *
     * @param type type
     * @return {@code true} if configured
     */
    boolean hasConfiguredCopying(Class<?> type) {
        return shallows.contains(type) || type.getDeclaredAnnotation(TypeCopier.class) != null;
    }

    /**
     * Tells whether values of the declared type are of this very class: a final class or an enum whose constants
     * have no bodies.
     *
     * @param type declared type
     * @return {@code true} if all values of the type are of this class
     */
    static boolean isExact(Class<?> type) {
        if (type.isEnum()) {
            return Arrays.stream(type.getEnumConstants()).allMatch(constant -> constant.getClass() == type);
        }
        return Modifier.isFinal(type.getModifiers());
    }

    /**
     * Tells whether instances of the type are shared as types of other JVM languages or of libraries: a Kotlin or
     * Scala singleton, compared by identity, a meta class of Groovy, an object of the cloner or a logger.
     */
    private static boolean isSharedLibraryType(Class<?> type) {
        return LanguageTypes.isShared(type) || LibraryTypes.isShared(type);
    }

    /**
     * Default copiers of JDK types except hidden classes: immutable objects and objects of the running JVM are
     * shared, uncopyable types fail, discarded types become {@code null}, some types are cloned with their
     * {@code clone()} method.
     *
     * @return copier or {@code null} if the type is copied by its model
     */
    private ObjectCopier<?> jdkCopier(Class<?> type) {
        TypeKinds kinds = JdkPlatform.current().typeKinds();
        checkCopyable(type, kinds);
        if (kinds.isDiscarded(type)) {
            return ObjectCopier.NULL;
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
     * Fails for the live objects of the JVM and of the languages: neither shared nor copied unless the type policy or a
     * copier says so, even in shallow mode.
     */
    private static void checkCopyable(Class<?> type, TypeKinds kinds) {
        if (kinds.isUncopyable(type)) {
            throw new UncopyableObjectException(type);
        }
        if (kinds.isIteratorOfRebuilt(type)) {
            throw new UncopyableObjectException(type, "an iterator of a linked list, a deque or a hash table is not "
                + "copied: it keeps a position in the structure of the original, and the clone of the collection is "
                + "built again from its elements", null);
        }
        Optional<String> uncopyable = LanguageTypes.uncopyable(type);
        if (uncopyable.isPresent()) {
            throw new UncopyableObjectException(type, uncopyable.get(), null);
        }
    }

    /**
     * Copier of an array type.
     */
    private ObjectCopier<?> arrayCopier(Class<?> type) {
        Class<?> componentType = type.getComponentType();
        if (componentType.isPrimitive() || componentType.isEnum()) {
            return ObjectCopier.CLONEABLE;
        }
        if (Modifier.isFinal(componentType.getModifiers())
            && typePolicy.getAction(componentType) == CopyAction.ORIGINAL && !chosenPerObject.test(componentType)) {
            // every element is of this type and is shared, whatever the object: the array is cloned shallowly
            return ObjectCopier.CLONEABLE;
        }
        return ObjectCopier.OBJECT_ARRAY;
    }

    /**
     * Creates the copier named by the annotation.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private ObjectCopier<?> annotationCopier(TypeCopier annotation) {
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

}
