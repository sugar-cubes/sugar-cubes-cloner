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

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.Optional;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Contract of copy constructors, which the build tools of the cloner add to classes: the type of the marker
 * parameter and the methods called by the generated code.
 *
 * <p>A copy constructor of class {@code C} is a synthetic constructor
 * {@code C(CopyConstructors marker, C original, CopyContext context)}, the marker is always {@code null}. It is private
 * in final classes and protected in the others, so constructors of subclasses can call it. It calls the copy
 * constructor of the superclass, or the constructor without arguments of {@code Object} and then
 * {@link #register(CopyContext, Object)}; then copies the fields declared by {@code C}: primitive values as they are,
 * references by {@link #copy(CopyContext, Object, Object, Class, String, String)}. The class also gets the field
 * {@value #FIELD_COUNT}, the number of the fields copied.</p>
 *
 * <p>The constructor writes final fields directly and creates the clone without {@code ReflectionFactory} or
 * {@code Unsafe}. The cloner uses it when the field policy copies all fields of the class by default.</p>
 *
 * @author Maxim Butov
 */
public final class CopyConstructors {

    /**
     * Internal name of this class, for the generated code.
     */
    public static final String INTERNAL_NAME = "io/github/sugarcubes/cloner/generation/CopyConstructors";

    /**
     * Name of the {@code private static final int} field which the build tools add with the copy constructor: the
     * number of the instance fields which it copies. A field added to the class later, e.g. by another agent, would
     * not be copied, so the cloner does not use the constructor then. Classes enhanced by older versions have none.
     */
    public static final String FIELD_COUNT = "$copiedFields";

    private CopyConstructors() {
    }

    /**
     * Returns the descriptor of the copy constructor of the class.
     *
     * @param internalName internal name of the class
     * @return constructor descriptor
     */
    public static String descriptor(String internalName) {
        return String.format("(L%s;L%s;Lio/github/sugarcubes/cloner/CopyContext;)V", INTERNAL_NAME, internalName);
    }

    /**
     * Finds the copy constructor declared by the class.
     *
     * @param <T> type
     * @param type class
     * @return constructor or empty if the class has none, or if its constructors cannot be listed: a constructor has a
     *     parameter of a class which is absent at run time, an optional dependency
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
            if (Arrays.equals(constructor.getParameterTypes(), new Class<?>[] {CopyConstructors.class, type,
                CopyContext.class})) {
                return Optional.of((Constructor<T>) constructor);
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
     * @return constructor or empty if the class or a superclass has none
     */
    public static <T> Optional<Constructor<T>> findCallable(Class<T> type) {
        Optional<Constructor<T>> constructor = find(type);
        for (Class<?> superclass = type.getSuperclass(); constructor.isPresent() && !isRoot(superclass);
            superclass = superclass.getSuperclass()) {
            if (!find(superclass).isPresent()) {
                return Optional.empty();
            }
        }
        return constructor;
    }

    /**
     * Tells whether the copy constructors of the subclasses of the class call its constructor without arguments.
     */
    private static boolean isRoot(Class<?> type) {
        return type == null || type == Object.class || "java.lang.Record".equals(type.getName());
    }

    /**
     * Registers the clone before its fields are copied, so reference cycles get it. Called by the copy constructor of
     * the topmost class.
     *
     * @param context copy context
     * @param clone clone being constructed
     */
    @HotPath("called by every copy constructor")
    public static void register(CopyContext context, Object clone) {
        context.register(clone);
    }

    /**
     * Copies the value of a reference field. If the clone of the value is being created right now (a reference
     * cycle), returns {@code null} and writes the field when the clone is ready.
     *
     * @param context copy context
     * @param value original value of the field
     * @param target clone being constructed
     * @param declaringClass class declaring the field
     * @param field name of the field
     * @return clone of the value or {@code null}
     * @throws Exception if copying fails
     */
    @HotPath("called by copy constructors for every reference field")
    public static Object copy(CopyContext context, Object value, Object target, Class<?> declaringClass, String field)
        throws Exception {
        return copy(context, value, target, declaringClass, field, null);
    }

    /**
     * Copies the value of a reference field, as {@link #copy(CopyContext, Object, Object, Class, String)}; the field
     * is also identified by its descriptor, so two fields of one name (written by obfuscators) are told apart. Called
     * by the copy constructors of the build tools of this version, the older ones call the method without it.
     *
     * @param context copy context
     * @param value original value of the field
     * @param target clone being constructed
     * @param declaringClass class declaring the field
     * @param field name of the field
     * @param descriptor descriptor of the type of the field
     * @return clone of the value, or {@code null} if it is set later
     * @throws Exception if copying fails
     */
    @HotPath("called by copy constructors for every reference field")
    public static Object copy(CopyContext context, Object value, Object target, Class<?> declaringClass, String field,
        String descriptor) throws Exception {
        if (value == null) {
            return null;
        }
        Object clone = context.copyNow(value);
        if (clone != CopyContext.PENDING) {
            return clone;
        }
        if (!(context instanceof PendingFieldContext)) {
            throw new ClonerException(String.format("Copy constructor of %s called outside of the cloner.",
                declaringClass.getName()));
        }
        ((PendingFieldContext) context).subscribeField(value, target, declaringClass, field, descriptor);
        return null;
    }

}
