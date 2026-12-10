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

import java.lang.annotation.Annotation;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Optional;
import java.util.OptionalInt;

import io.github.sugarcubes.cloner.util.ClassUtils;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;

/**
 * Types of Kotlin, Scala and Groovy which the cloner treats specially, recognized by names, so the cloner does not
 * depend on these languages.
 *
 * <p>Shared, as enum constants are:</p>
 * <ul>
 *     <li>Kotlin singletons: {@code object}, {@code data object} and {@code companion object} declarations, e.g.
 *     {@code kotlin.collections.EmptyList} or {@code kotlin.UNINITIALIZED_VALUE};</li>
 *     <li>Scala singletons: {@code object} and {@code case object} declarations, e.g. {@code Nil} or {@code None},
 *     and the cases of Scala 3 enums without parameters;</li>
 *     <li>meta classes of Groovy: they describe classes, not objects, and hold caches of the runtime.</li>
 * </ul>
 *
 * <p>Kotlin and Scala code compares singletons by identity: a copy would break it (e.g. an uninitialized
 * {@code lazy}, a list ending with a copy of {@code Nil} or a {@code match} with a copy of {@code None}).</p>
 *
 * <p>Uncopyable: jobs of {@code kotlinx.coroutines} (scopes, launched coroutines, deferred values) and futures of
 * Scala. A copy of a job or a future would never complete.</p>
 *
 * <p>A Kotlin class carries the annotation {@code kotlin.Metadata}, its kind {@code k} is {@code 1} for classes,
 * including objects, {@code 3} for synthetic classes, e.g. lambdas compiled to classes (Kotlin 1.x, or
 * {@code -Xlambdas=class}). An {@code object} or a lambda class capturing nothing keeps its instance in the field
 * {@code public static final INSTANCE} of its own type, a companion object in a static final field of the enclosing
 * class; ordinary Kotlin classes have neither. A Scala {@code object} keeps its instance in the field
 * {@code public static final MODULE$}, a case of a Scala 3 enum implements {@code scala.runtime.EnumValue}.</p>
 *
 * @author Maxim Butov
 */
final class LanguageTypes {

    private static final String KOTLIN_METADATA = "kotlin.Metadata";

    /**
     * Kind of {@code kotlin.Metadata} for classes, the default value of {@code k}.
     */
    private static final int KOTLIN_CLASS_KIND = 1;

    private static final String KOTLIN_INSTANCE = "INSTANCE";

    private static final String KOTLIN_JOB = "kotlinx.coroutines.Job";

    private static final String SCALA_MODULE = "MODULE$";

    private static final String SCALA_ENUM_VALUE = "scala.runtime.EnumValue";

    private static final String SCALA_FUTURE = "scala.concurrent.Future";

    private static final String GROOVY_META_CLASS = "groovy.lang.MetaClass";

    /**
     * Accessors of the kind {@code k} by the classes of {@code kotlin.Metadata}: every class loader of Kotlin has its
     * own one. Empty if the annotation has no such member.
     */
    private static final ClassValue<Optional<MethodHandle>> KOTLIN_KINDS = new ClassValue<Optional<MethodHandle>>() {
        @Override
        protected Optional<MethodHandle> computeValue(Class<?> metadata) {
            try {
                return Optional.of(MethodHandles.publicLookup()
                    .findVirtual(metadata, "k", MethodType.methodType(int.class)));
            }
            catch (ReflectiveOperationException e) {
                return Optional.empty();
            }
        }
    };

    private static final ClassValue<Boolean> SHARED = new ClassValue<Boolean>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return isKotlinObject(type) || isScalaObject(type) || ClassUtils.implementsInterface(type, SCALA_ENUM_VALUE)
                || ClassUtils.implementsInterface(type, GROOVY_META_CLASS);
        }
    };

    private static final ClassValue<Optional<String>> UNCOPYABLE = new ClassValue<Optional<String>>() {
        @Override
        protected Optional<String> computeValue(Class<?> type) {
            if (ClassUtils.implementsInterface(type, KOTLIN_JOB)) {
                return Optional.of("jobs of Kotlin coroutines are not copied");
            }
            if (ClassUtils.implementsInterface(type, SCALA_FUTURE)) {
                return Optional.of("futures of Scala are not copied");
            }
            return Optional.empty();
        }
    };

    private LanguageTypes() {
    }

    /**
     * Tells whether instances of the class are shared: Kotlin and Scala singletons, meta classes of Groovy.
     *
     * @param type class
     * @return {@code true} for a shared class
     */
    static boolean isShared(Class<?> type) {
        return SHARED.get(type);
    }

    /**
     * Tells why instances of the class cannot be copied: jobs of Kotlin coroutines, futures of Scala.
     *
     * @param type class
     * @return the reason or empty if the instances may be copied
     */
    static Optional<String> uncopyable(Class<?> type) {
        return UNCOPYABLE.get(type);
    }

    /**
     * A Kotlin {@code object}, {@code data object}, {@code companion object} or a lambda class capturing nothing.
     * An {@code object} holds its instance in {@code INSTANCE} and has no constructor for others; a class which only
     * keeps one of its instances in a field of this name ({@code @JvmField val INSTANCE} of its companion) is an
     * ordinary class, whose objects are copied. A lambda class is not a class for Kotlin ({@code k} is not 1).
     */
    private static boolean isKotlinObject(Class<?> type) {
        OptionalInt kind = kotlinKindOf(type);
        if (!kind.isPresent()) {
            return false;
        }
        if (kind.getAsInt() != KOTLIN_CLASS_KIND) {
            return holdsItself(type, KOTLIN_INSTANCE);
        }
        return (holdsItself(type, KOTLIN_INSTANCE) && hasOnlyPrivateConstructors(type)) || isKotlinCompanion(type);
    }

    private static boolean hasOnlyPrivateConstructors(Class<?> type) {
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            if (!Modifier.isPrivate(constructor.getModifiers())) {
                return false;
            }
        }
        return true;
    }

    /**
     * A Scala {@code object} or {@code case object}: {@code static final MODULE$} of its own type.
     */
    private static boolean isScalaObject(Class<?> type) {
        return holdsItself(type, SCALA_MODULE);
    }

    /**
     * Returns the kind of {@code kotlin.Metadata} of the class.
     *
     * @return kind or empty for a class which is not compiled by Kotlin
     */
    private static OptionalInt kotlinKindOf(Class<?> type) {
        for (Annotation annotation : type.getDeclaredAnnotations()) {
            Class<? extends Annotation> annotationType = annotation.annotationType();
            if (KOTLIN_METADATA.equals(annotationType.getName())) {
                Optional<MethodHandle> kind = KOTLIN_KINDS.get(annotationType);
                return kind.isPresent() ? OptionalInt.of(kotlinKindOf(kind.get(), annotation)) : OptionalInt.empty();
            }
        }
        return OptionalInt.empty();
    }

    private static int kotlinKindOf(MethodHandle kind, Annotation metadata) {
        return ClonerExceptionUtils.replaceException(() -> (int) kind.invoke(metadata));
    }

    /**
     * The class holds its instance in a static final field of its own type with the name.
     */
    private static boolean holdsItself(Class<?> type, String name) {
        try {
            return isConstantOf(type.getDeclaredField(name), type);
        }
        catch (NoSuchFieldException e) {
            return false;
        }
    }

    /**
     * A Kotlin companion object: the enclosing class holds it in a static final field named as the companion,
     * {@code Companion} or the name given to it. Any other static final field of the type of a nested class is a
     * property of the companion or of an enclosing object which keeps an instance of an ordinary class.
     */
    private static boolean isKotlinCompanion(Class<?> type) {
        Class<?> enclosing = type.getDeclaringClass();
        if (enclosing == null) {
            return false;
        }
        try {
            return isConstantOf(enclosing.getDeclaredField(type.getSimpleName()), type);
        }
        catch (NoSuchFieldException e) {
            return false;
        }
    }

    private static boolean isConstantOf(Field field, Class<?> type) {
        int modifiers = field.getModifiers();
        return Modifier.isStatic(modifiers) && Modifier.isFinal(modifiers) && field.getType() == type;
    }

}
