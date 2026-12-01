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
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Optional;
import java.util.OptionalInt;

import io.github.sugarcubes.cloner.util.ClassUtils;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;

/**
 * Kotlin types which the cloner treats specially, recognized by names, so the cloner does not depend on Kotlin.
 *
 * <p>Singletons: {@code object}, {@code data object} and {@code companion object} declarations, e.g.
 * {@code kotlin.collections.EmptyList} or {@code kotlin.UNINITIALIZED_VALUE}. Their instances are shared, as enum
 * constants are: Kotlin code compares them by identity, a copy would break it (e.g. an uninitialized {@code lazy}).</p>
 *
 * <p>Uncopyable: jobs of {@code kotlinx.coroutines} (scopes, launched coroutines, deferred values). A copy of a job
 * would be a coroutine which never resumes and never completes.</p>
 *
 * <p>A Kotlin class carries the annotation {@code kotlin.Metadata}, its kind {@code k} is {@code 1} for classes,
 * including objects, {@code 3} for synthetic classes, e.g. lambdas compiled to classes (Kotlin 1.x, or
 * {@code -Xlambdas=class}). An {@code object} or a lambda class capturing nothing keeps its instance in the field
 * {@code public static final INSTANCE} of its own type, a companion object in a static final field of the enclosing
 * class; ordinary Kotlin classes have neither.</p>
 *
 * @author Maxim Butov
 */
final class KotlinTypes {

    private static final String METADATA = "kotlin.Metadata";

    /**
     * Kind of {@code kotlin.Metadata} for classes, the default value of {@code k}.
     */
    private static final int CLASS_KIND = 1;

    private static final String INSTANCE = "INSTANCE";

    private static final String JOB = "kotlinx.coroutines.Job";

    /**
     * Accessors of the kind {@code k} by the classes of {@code kotlin.Metadata}: every class loader of Kotlin has its
     * own one. Empty if the annotation has no such member.
     */
    private static final ClassValue<Optional<MethodHandle>> KINDS = new ClassValue<Optional<MethodHandle>>() {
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

    private static final ClassValue<Boolean> OBJECTS = new ClassValue<Boolean>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            OptionalInt kind = kindOf(type);
            return kind.isPresent() && (holdsItself(type) || kind.getAsInt() == CLASS_KIND && isCompanion(type));
        }
    };

    private static final ClassValue<Boolean> UNCOPYABLE = new ClassValue<Boolean>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            return ClassUtils.implementsInterface(type, JOB);
        }
    };

    private KotlinTypes() {
    }

    /**
     * Tells whether the class is a Kotlin singleton.
     *
     * @param type class
     * @return {@code true} for an {@code object}, a {@code data object}, a {@code companion object} or a lambda class
     *     capturing nothing
     */
    static boolean isObject(Class<?> type) {
        return OBJECTS.get(type);
    }

    /**
     * Tells whether instances of the class cannot be copied: jobs of {@code kotlinx.coroutines}.
     *
     * @param type class
     * @return {@code true} for a job
     */
    static boolean isUncopyable(Class<?> type) {
        return UNCOPYABLE.get(type);
    }

    /**
     * Returns the kind of {@code kotlin.Metadata} of the class.
     *
     * @return kind or empty for a class which is not compiled by Kotlin
     */
    private static OptionalInt kindOf(Class<?> type) {
        for (Annotation annotation : type.getDeclaredAnnotations()) {
            Class<? extends Annotation> annotationType = annotation.annotationType();
            if (METADATA.equals(annotationType.getName())) {
                Optional<MethodHandle> kind = KINDS.get(annotationType);
                return kind.isPresent() ? OptionalInt.of(kindOf(kind.get(), annotation)) : OptionalInt.empty();
            }
        }
        return OptionalInt.empty();
    }

    private static int kindOf(MethodHandle kind, Annotation metadata) {
        return ClonerExceptionUtils.replaceException(() -> (int) kind.invoke(metadata));
    }

    /**
     * An {@code object}: {@code public static final INSTANCE} of its own type.
     */
    private static boolean holdsItself(Class<?> type) {
        try {
            return isConstantOf(type.getDeclaredField(INSTANCE), type);
        }
        catch (NoSuchFieldException e) {
            return false;
        }
    }

    /**
     * A companion object: a static final field of its type in the enclosing class.
     */
    private static boolean isCompanion(Class<?> type) {
        Class<?> enclosing = type.getDeclaringClass();
        if (enclosing == null) {
            return false;
        }
        for (Field field : enclosing.getDeclaredFields()) {
            if (isConstantOf(field, type)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isConstantOf(Field field, Class<?> type) {
        int modifiers = field.getModifiers();
        return Modifier.isStatic(modifiers) && Modifier.isFinal(modifiers) && field.getType() == type;
    }

}
