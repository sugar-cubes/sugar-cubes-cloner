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

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;

import static io.github.sugarcubes.cloner.util.ClonerExceptionUtils.replaceException;

/**
 * Class-related utilities.
 *
 * @author Maxim Butov
 */
public final class ClassUtils {

    private static final String SERIAL_PERSISTENT_FIELDS = "serialPersistentFields";

    /**
     * The platform class loader (JDK 9+) or the extension class loader (JDK 8).
     */
    private static final ClassLoader PLATFORM_LOADER = ClassLoader.getSystemClassLoader().getParent();

    /**
     * Checks the availability of the class in current class loader.
     *
     * @param className name of the class
     * @return {@code true} if class is available
     */
    public static boolean isClassAvailable(String className) {
        try {
            Class.forName(className);
            return true;
        }
        catch (ClassNotFoundException e) {
            return false;
        }
    }

    /**
     * Checks whether an instance of the type can be allocated without arguments, as instance allocators do.
     * Interfaces, abstract classes and primitives have no own instances. Arrays have, but an array is created
     * with its length, so arrays are copied by separate copiers and never reach instance allocators.
     *
     * @param type class
     * @return {@code true} if an instance of the type can be allocated without arguments
     */
    public static boolean isAllocatable(Class<?> type) {
        return !type.isArray() && !type.isPrimitive() && !Modifier.isAbstract(type.getModifiers());
    }

    /**
     * Checks whether the field is a {@code static final} reference field and not synthetic: a field whose value may
     * be a constant of its class. Not {@code serialPersistentFields}: the description of the serial form, which the
     * objects never reference. The marker of a {@code java.beans.Expression} which is not evaluated yet is such a field
     * too, though the JDK has not declared it final.
     *
     * @param field field
     * @return {@code true} if the value of the field may be a constant of its class
     */
    public static boolean isStaticReference(Field field) {
        int modifiers = field.getModifiers();
        return Modifier.isStatic(modifiers) && (Modifier.isFinal(modifiers) || isUnboundValue(field))
            && !field.isSynthetic() && !field.getType().isPrimitive()
            && !SERIAL_PERSISTENT_FIELDS.equals(field.getName());
    }

    /**
     * Checks the field by names: the module {@code java.desktop} may be absent.
     */
    private static boolean isUnboundValue(Field field) {
        return "unbound".equals(field.getName()) && "java.beans.Expression".equals(field.getDeclaringClass().getName());
    }

    /**
     * Initializes the class, so its static fields have their values: field adapters read them without initializing
     * it. A class not found by its name (a hidden class) is left as it is.
     *
     * @param type class
     */
    public static void initialize(Class<?> type) {
        try {
            Class.forName(type.getName(), true, type.getClassLoader());
        }
        catch (ClassNotFoundException e) {
            // a hidden class, initialized with its first instance
        }
    }

    /**
     * Checks whether the class belongs to the JDK: it is loaded by the bootstrap class loader or by the platform
     * (JDK 9+) or extension (JDK 8) class loader.
     *
     * @param type class
     * @return {@code true} for a class of the JDK
     */
    public static boolean isJdkClass(Class<?> type) {
        ClassLoader loader = type.getClassLoader();
        return loader == null || loader == PLATFORM_LOADER;
    }

    /**
     * Checks whether the class declares a constructor without parameters.
     *
     * @param type class
     * @return {@code true} if there is a constructor without parameters
     */
    public static boolean hasNoArgConstructor(Class<?> type) {
        return Arrays.stream(type.getDeclaredConstructors()).anyMatch(constructor -> constructor.getParameterCount() == 0);
    }

    /**
     * Checks whether the class is the type, extends it or implements it, directly or by its superclasses and
     * superinterfaces. The type is given by its name, so it does not have to be visible to the class loader of the
     * cloner.
     *
     * @param type class
     * @param superTypeName binary name of a class or an interface
     * @return {@code true} if the class is a subtype of the type
     */
    public static boolean isSubtype(Class<?> type, String superTypeName) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            if (superTypeName.equals(current.getName())) {
                return true;
            }
        }
        return implementsInterface(type, superTypeName);
    }

    /**
     * Checks whether the class implements the interface, directly or by its superclasses and superinterfaces. The
     * interface is given by its name, so it does not have to be visible to the class loader of the cloner.
     *
     * @param type class
     * @param interfaceName binary name of the interface
     * @return {@code true} if the class implements the interface
     */
    public static boolean implementsInterface(Class<?> type, String interfaceName) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            for (Class<?> implemented : current.getInterfaces()) {
                if (interfaceName.equals(implemented.getName()) || implementsInterface(implemented, interfaceName)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Version of {@link Class#forName(String)} with unchecked exception.
     *
     * @param className class name
     * @param <T> type
     * @return {@link Class} instance
     */
    public static <T> Class<T> classForName(String className) {
        return (Class<T>) replaceException(() -> Class.forName(className));
    }

    /**
     * Utility class.
     */
    private ClassUtils() {
    }

}
