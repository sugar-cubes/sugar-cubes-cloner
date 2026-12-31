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
package io.github.sugarcubes.cloner.util;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Modifier;
import java.util.Arrays;

/**
 * Value classes (JEP 401): their objects have no identity, and the JVM may keep the value itself in a field, not a
 * reference to it.
 *
 * @author Maxim Butov
 */
public final class ValueClasses {

    /**
     * {@code Class.isValue()}, or {@code null} if the JDK has no value classes.
     */
    private static final MethodHandle IS_VALUE = isValue();

    private static MethodHandle isValue() {
        try {
            return MethodHandles.publicLookup()
                .findVirtual(Class.class, "isValue", MethodType.methodType(boolean.class));
        }
        catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /**
     * Tells whether the class is a value class.
     *
     * @param type class
     * @return {@code false} on a JDK without value classes, or with them switched off
     */
    public static boolean isValue(Class<?> type) {
        return IS_VALUE != null && ClonerExceptionUtils.replaceException(() -> (boolean) IS_VALUE.invokeExact(type));
    }

    /**
     * Tells whether the class is a value class whose objects have fields, declared by it or by its superclasses.
     *
     * @param type class
     * @return {@code false} for a class which is not a value class or has no instance fields
     */
    public static boolean isValueWithFields(Class<?> type) {
        if (!isValue(type)) {
            return false;
        }
        for (Class<?> declaring = type; declaring != null; declaring = declaring.getSuperclass()) {
            if (Arrays.stream(declaring.getDeclaredFields()).anyMatch(field -> !Modifier.isStatic(field.getModifiers()))) {
                return true;
            }
        }
        return false;
    }

    private ValueClasses() {
    }

}
