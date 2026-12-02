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
package io.github.sugarcubes.cloner.bytecode;

/**
 * Field of a generated class, or added to a class.
 *
 * @author Maxim Butov
 */
public final class FieldSpec {

    private final int access;

    private final String name;

    private final String descriptor;

    private final Object constantValue;

    /**
     * Creates the field.
     *
     * @param access access flags ({@link java.lang.reflect.Modifier} values)
     * @param name field name
     * @param descriptor field descriptor
     */
    public FieldSpec(int access, String name, String descriptor) {
        this(access, name, descriptor, null);
    }

    /**
     * Creates a static final field with a constant value (the {@code ConstantValue} attribute).
     *
     * @param access access flags ({@link java.lang.reflect.Modifier} values)
     * @param name field name
     * @param descriptor field descriptor
     * @param constantValue {@link Integer}, {@link Long}, {@link Float}, {@link Double}, {@link String} or
     *     {@code null}
     */
    public FieldSpec(int access, String name, String descriptor, Object constantValue) {
        this.access = access;
        this.name = name;
        this.descriptor = descriptor;
        this.constantValue = constantValue;
    }

    /**
     * Returns the access flags.
     *
     * @return access flags
     */
    public int getAccess() {
        return access;
    }

    /**
     * Returns the field name.
     *
     * @return field name
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the field descriptor.
     *
     * @return field descriptor
     */
    public String getDescriptor() {
        return descriptor;
    }

    /**
     * Returns the constant value.
     *
     * @return constant value or {@code null}
     */
    public Object getConstantValue() {
        return constantValue;
    }

}
