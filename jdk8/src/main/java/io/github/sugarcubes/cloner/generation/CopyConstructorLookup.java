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
package io.github.sugarcubes.cloner.generation;

import java.lang.annotation.Annotation;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Optional;
import java.util.stream.Stream;

import io.github.sugarcubes.cloner.CopyContext;

/**
 * Finds the copy constructors which this version of the cloner can use, see {@link CopyConstructors}.
 *
 * @author Maxim Butov
 */
public final class CopyConstructorLookup {

    /**
     * Beginning of the simple name of the markers which the build tools add to the packages of the enhanced classes.
     */
    static final String MARKER = "$CopyConstructor";

    private static final int PARAMETER_COUNT = 3;

    /**
     * Who has written a copy constructor, told by its parameters.
     */
    private enum Origin {

        /**
         * The build tools before 2.4.0.
         */
        OLD_TOOLS,

        /**
         * The build tools: the marker is in the package of the class.
         */
        TOOLS,

        /**
         * The agent: the marker is {@link CopyConstructor}.
         */
        AGENT;

        /**
         * Tells whether a constructor of this origin calls a constructor of the other one in the superclass. A class
         * enhanced by the build tools calls the constructor which the superclass had in the build; a superclass built
         * again without the tools and enhanced by the agent has another one, the call would fail with
         * {@link NoSuchMethodError}. The agent reads the superclass when it loads the class.
         */
        boolean calls(Origin inherited) {
            return this == inherited || (this == AGENT && inherited == TOOLS);
        }

    }

    private CopyConstructorLookup() {
    }

    /**
     * Finds the copy constructor declared by the class which this version of the cloner can use.
     *
     * @param <T> type
     * @param type class
     * @return constructor or empty if the class has none, or if its constructors cannot be listed: a constructor has a
     *     parameter of a class which is absent at run time, an optional dependency; also if the constructor is of a newer
     *     contract, calls another copy of the cloner or one which is absent, copies other fields than the class
     *     declares, or has lost its annotation
     */
    @SuppressWarnings("unchecked")
    public static <T> Optional<Constructor<T>> find(Class<T> type) {
        Constructor<?>[] constructors;
        try {
            constructors = type.getDeclaredConstructors();
        }
        catch (NoClassDefFoundError e) {
            return Optional.empty();
        }
        for (Constructor<?> constructor : constructors) {
            Origin origin = originOf(constructor);
            if (origin != null) {
                return origin == Origin.OLD_TOOLS || isUsable(constructor) ? Optional.of((Constructor<T>) constructor)
                    : Optional.empty();
            }
        }
        return Optional.empty();
    }

    /**
     * Finds the copy constructor which can run: declared by the class, and by its superclasses up to {@code Object} or
     * {@code Record}, whose copy constructors it calls. A superclass compiled again without the build tools would fail
     * the call with {@code NoSuchMethodError}.
     *
     * @param <T> type
     * @param type class
     * @return constructor or empty if the class or a superclass has none which this version of the cloner can use, or if
     *     they call other constructors than the superclasses have
     */
    public static <T> Optional<Constructor<T>> findCallable(Class<T> type) {
        Optional<Constructor<T>> constructor = find(type);
        if (!constructor.isPresent()) {
            return constructor;
        }
        Origin origin = originOf(constructor.get());
        for (Class<?> superclass = type.getSuperclass(); !isRoot(superclass); superclass = superclass.getSuperclass()) {
            Optional<? extends Constructor<?>> inherited = find(superclass);
            if (!inherited.isPresent() || !origin.calls(originOf(inherited.get()))) {
                return Optional.empty();
            }
            origin = originOf(inherited.get());
        }
        return constructor;
    }

    /**
     * Returns the origin of the copy constructor, {@code null} for another constructor.
     */
    private static Origin originOf(Constructor<?> constructor) {
        Class<?>[] parameters = constructor.getParameterTypes();
        Class<?> type = constructor.getDeclaringClass();
        if (parameters.length != PARAMETER_COUNT || parameters[1] != type) {
            return null;
        }
        Class<?> marker = parameters[0];
        Class<?> context = parameters[2];
        if (marker == CopyConstructors.class && context == CopyContext.class) {
            return Origin.OLD_TOOLS;
        }
        if (context != Object.class || !marker.isAnnotation()) {
            return null;
        }
        if (marker == CopyConstructor.class) {
            return Origin.AGENT;
        }
        String packagePrefix = type.getName().substring(0, type.getName().lastIndexOf('.') + 1);
        return marker.getName().startsWith(packagePrefix + MARKER) ? Origin.TOOLS : null;
    }

    /**
     * Tells whether the annotation of the constructor names a contract which this version knows, this very cloner and the
     * fields which the class declares. A constructor without the annotation, e.g. removed by an obfuscator, is not used,
     * nor one without an element.
     */
    private static boolean isUsable(Constructor<?> constructor) {
        Annotation marker = constructor.getDeclaredAnnotation(
            constructor.getParameterTypes()[0].asSubclass(Annotation.class));
        if (marker == null) {
            return false;
        }
        Object contract = element(marker, "contract");
        Object fields = element(marker, "fields");
        // the fields of a newer contract may mean something else
        return contract instanceof Integer && (Integer) contract <= CopyConstructors.CONTRACT
            // resolved by the class loader of the class, as the calls in the code of the constructor
            && element(marker, "cloner") == CopyConstructors.class
            && fields instanceof String[]
            && Arrays.equals(sorted(Arrays.stream((String[]) fields)),
                sorted(Arrays.stream(constructor.getDeclaringClass().getDeclaredFields())
                    .filter(field -> !Modifier.isStatic(field.getModifiers())).map(Field::getName)));
    }

    /**
     * Returns the element of the marker. Its type is not public and may be in a package which is closed to the cloner:
     * the handler of the annotation is asked, a call of the method would need the package opened.
     *
     * @return value, {@code null} if the annotation has no such element, if its value is a class which is absent, or if
     *     the JVM represents the annotation without a handler
     */
    // the handler declares Throwable
    @SuppressWarnings("checkstyle:IllegalCatch")
    private static Object element(Annotation marker, String name) {
        try {
            return Proxy.getInvocationHandler(marker).invoke(marker, marker.annotationType().getDeclaredMethod(name),
                new Object[0]);
        }
        catch (Throwable e) {
            return null;
        }
    }

    /**
     * The order of the declared fields is not specified, and an obfuscator gives fields of different types one name.
     */
    private static Object[] sorted(Stream<String> names) {
        return names.sorted().toArray();
    }

    /**
     * Tells whether the copy constructors of the subclasses of the class call its constructor without arguments.
     */
    private static boolean isRoot(Class<?> type) {
        return type == null || type == Object.class || "java.lang.Record".equals(type.getName());
    }

}
