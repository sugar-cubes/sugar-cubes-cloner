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

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Contract of copy constructors, which the build tools and the agent of the cloner add to classes: the methods called by
 * the generated code.
 *
 * <p>A copy constructor of class {@code C} is a synthetic constructor {@code C(marker, C original, Object context)}, see
 * {@link CopyConstructor} for the marker, which is always {@code null}; the context is a {@link CopyContext}. It is
 * private in final classes and protected in the others, so constructors of subclasses can call it. It calls the copy
 * constructor of the superclass, or the constructor without arguments of {@code Object} and then
 * {@link #register(CopyContext, Object)}; then copies the fields declared by {@code C}: primitive values as they are,
 * references by {@link #copy(CopyContext, Object, Object, Class, String, String)}. The annotation of the constructor
 * tells the version of this contract, this class, the marker of the called constructor of the superclass and the fields
 * copied. {@link CopyConstructorLookup} finds the constructors.</p>
 *
 * <p>The build tools before 2.4.0 wrote {@code C(CopyConstructors marker, C original, CopyContext context)} without an
 * annotation.</p>
 *
 * <p>The constructor writes final fields directly and creates the clone without {@code ReflectionFactory} or
 * {@code Unsafe}. The cloner uses it when the field policy copies all fields of the class by default.</p>
 *
 * @author Maxim Butov
 */
public final class CopyConstructors {

    /**
     * Version of the contract which this class implements. It grows when the generated code needs a method which this
     * class has not had. Version 1 is the contract of the build tools 2.3.0, whose copy constructors have no
     * annotation.
     */
    public static final int CONTRACT = 2;

    private CopyConstructors() {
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
