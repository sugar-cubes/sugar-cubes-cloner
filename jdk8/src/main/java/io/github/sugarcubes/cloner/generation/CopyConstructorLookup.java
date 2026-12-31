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
            if (isCopyConstructor(constructor)) {
                return isOld(constructor) || isUsable(constructor) ? Optional.of((Constructor<T>) constructor)
                    : Optional.empty();
            }
        }
        return Optional.empty();
    }

    /**
     * Finds the copy constructor which can run: declared by the class, and by its superclasses up to {@code Object} or
     * {@code Record}, whose copy constructors it calls. A constructor calls the one which the superclass had when it was
     * written. The superclass may have none now or another one, e.g. if the library of the superclass was built again
     * without the build tools or by other ones: the call would fail with {@link NoSuchMethodError}. With another
     * class loader the superclass may have a marker of the same name, and the call would fail with
     * {@link LinkageError}.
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
        Constructor<?> caller = constructor.get();
        for (Class<?> superclass = type.getSuperclass(); !isRoot(superclass); superclass = superclass.getSuperclass()) {
            Optional<? extends Constructor<?>> inherited = find(superclass);
            if (!inherited.isPresent() || calledMarker(caller) != markerOf(inherited.get())) {
                return Optional.empty();
            }
            caller = inherited.get();
        }
        return constructor;
    }

    /**
     * Tells whether the constructor is a copy constructor by its parameters: of the build tools before 2.4.0, of the
     * agent, or of the build tools, whose marker is in the package of the class.
     */
    private static boolean isCopyConstructor(Constructor<?> constructor) {
        Class<?>[] parameters = constructor.getParameterTypes();
        Class<?> type = constructor.getDeclaringClass();
        if (parameters.length != PARAMETER_COUNT || parameters[1] != type) {
            return false;
        }
        Class<?> marker = parameters[0];
        Class<?> context = parameters[2];
        if (marker == CopyConstructors.class) {
            return context == CopyContext.class;
        }
        String packagePrefix = type.getName().substring(0, type.getName().lastIndexOf('.') + 1);
        return context == Object.class && marker.isAnnotation()
            && (marker == CopyConstructor.class || marker.getName().startsWith(packagePrefix + MARKER));
    }

    private static Class<?> markerOf(Constructor<?> copyConstructor) {
        return copyConstructor.getParameterTypes()[0];
    }

    /**
     * Tells whether the build tools before 2.4.0 have written the copy constructor.
     */
    private static boolean isOld(Constructor<?> copyConstructor) {
        return markerOf(copyConstructor) == CopyConstructors.class;
    }

    private static Annotation annotationOf(Constructor<?> copyConstructor) {
        return copyConstructor.getDeclaredAnnotation(markerOf(copyConstructor).asSubclass(Annotation.class));
    }

    /**
     * Returns the marker of the constructor of the superclass which the copy constructor calls: the old ones call old
     * ones, the others name it.
     */
    private static Object calledMarker(Constructor<?> copyConstructor) {
        return isOld(copyConstructor) ? CopyConstructors.class : element(annotationOf(copyConstructor), "superMarker");
    }

    /**
     * Tells whether the annotation of the constructor names a contract which this version knows, this very cloner and the
     * fields which the class declares. A constructor without the annotation, e.g. removed by an obfuscator, is not used,
     * nor one without an element.
     */
    private static boolean isUsable(Constructor<?> constructor) {
        Annotation marker = annotationOf(constructor);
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
