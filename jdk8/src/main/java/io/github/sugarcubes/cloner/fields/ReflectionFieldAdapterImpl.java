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
package io.github.sugarcubes.cloner.fields;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.UncopyableObjectException;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.FieldAdapterFactory;
import io.github.sugarcubes.cloner.spi.Reflection;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.ClassUtils;
import io.github.sugarcubes.cloner.util.HotPath;
import io.github.sugarcubes.cloner.util.ValueClasses;

/**
 * Field adapter which uses {@link Field} methods. The field must be accessible.
 *
 * @author Maxim Butov
 */
public class ReflectionFieldAdapterImpl implements FieldAdapter {

    /**
     * Returns factory of adapters for fields made accessible by the reflection.
     *
     * @param reflection reflection which makes fields accessible
     * @return field adapter factory
     */
    public static FieldAdapterFactory factory(Reflection reflection) {
        return field -> reflection.tryMakeAccessible(field).map(ReflectionFieldAdapterImpl::new);
    }

    private final Field field;

    /**
     * Constructor.
     *
     * @param field accessible field
     */
    public ReflectionFieldAdapterImpl(Field field) {
        Checks.argNotNull(field, "field");
        this.field = field;
    }

    /**
     * Tells whether a JVM which checks the mutation of final fields will refuse to write the field: a final field needs a permission to the module
     * of the cloner and a package opened by the declaration of its module or by {@code --add-opens}; one opened when
     * the JVM runs, e.g. by the agent, is accessible and not writable.
     *
     * @return {@code true} if the field is final and may only be read
     */
    boolean isWriteDenied() {
        int modifiers = field.getModifiers();
        if (!Modifier.isFinal(modifiers) || Modifier.isStatic(modifiers)) {
            return false;
        }
        try {
            // the same check as of the write
            MethodHandles.lookup().unreflectSetter(field);
            return false;
        }
        catch (IllegalAccessException e) {
            return true;
        }
    }

    @HotPath
    @Override
    public <T> T getObject(Object target) throws Exception {
        return (T) field.get(target);
    }

    @HotPath
    @Override
    public <T> void setObject(Object target, T value) throws Exception {
        try {
            field.set(target, value);
        }
        catch (IllegalAccessException e) {
            throw denied(e);
        }
    }

    @HotPath
    @Override
    public int getInt(Object target) throws Exception {
        return field.getInt(target);
    }

    @HotPath
    @Override
    public void setInt(Object target, int value) throws Exception {
        try {
            field.setInt(target, value);
        }
        catch (IllegalAccessException e) {
            throw denied(e);
        }
    }

    @HotPath
    @Override
    public byte getByte(Object target) throws Exception {
        return field.getByte(target);
    }

    @HotPath
    @Override
    public void setByte(Object target, byte value) throws Exception {
        try {
            field.setByte(target, value);
        }
        catch (IllegalAccessException e) {
            throw denied(e);
        }
    }

    @HotPath
    @Override
    public boolean getBoolean(Object target) throws Exception {
        return field.getBoolean(target);
    }

    @HotPath
    @Override
    public void setBoolean(Object target, boolean value) throws Exception {
        try {
            field.setBoolean(target, value);
        }
        catch (IllegalAccessException e) {
            throw denied(e);
        }
    }

    @HotPath
    @Override
    public short getShort(Object target) throws Exception {
        return field.getShort(target);
    }

    @HotPath
    @Override
    public void setShort(Object target, short value) throws Exception {
        try {
            field.setShort(target, value);
        }
        catch (IllegalAccessException e) {
            throw denied(e);
        }
    }

    @HotPath
    @Override
    public char getChar(Object target) throws Exception {
        return field.getChar(target);
    }

    @HotPath
    @Override
    public void setChar(Object target, char value) throws Exception {
        try {
            field.setChar(target, value);
        }
        catch (IllegalAccessException e) {
            throw denied(e);
        }
    }

    @HotPath
    @Override
    public long getLong(Object target) throws Exception {
        return field.getLong(target);
    }

    @HotPath
    @Override
    public void setLong(Object target, long value) throws Exception {
        try {
            field.setLong(target, value);
        }
        catch (IllegalAccessException e) {
            throw denied(e);
        }
    }

    @HotPath
    @Override
    public float getFloat(Object target) throws Exception {
        return field.getFloat(target);
    }

    @HotPath
    @Override
    public void setFloat(Object target, float value) throws Exception {
        try {
            field.setFloat(target, value);
        }
        catch (IllegalAccessException e) {
            throw denied(e);
        }
    }

    @HotPath
    @Override
    public double getDouble(Object target) throws Exception {
        return field.getDouble(target);
    }

    @HotPath
    @Override
    public void setDouble(Object target, double value) throws Exception {
        try {
            field.setDouble(target, value);
        }
        catch (IllegalAccessException e) {
            throw denied(e);
        }
    }

    /**
     * Explains a denied write: the field is accessible, so the JVM denies the mutation of a final field (JEP 500,
     * JDK 26+, {@code --illegal-final-field-mutation=deny}).
     *
     * @param e exception of the write
     * @return exception to throw
     */
    private Exception denied(IllegalAccessException e) {
        if (!Modifier.isFinal(field.getModifiers())) {
            return e;
        }
        if (ValueClasses.isValue(field.getDeclaringClass())) {
            return new UncopyableObjectException(field.getDeclaringClass(), "the reflection does not write a field "
                + "declared by a value class (JEP 401): use the default toolset, and if the JVM denies the memory access "
                + "of Unsafe, start it with --add-opens java.base/jdk.internal.misc=ALL-UNNAMED", e);
        }
        boolean jdk = ClassUtils.isJdkClass(field.getDeclaringClass());
        return new ClonerException(String.format("The JVM denies writing the final field %s.%s by reflection. %s, or "
            + "choose another field access: FieldAccess.UNSAFE, or FieldAccess.VAR_HANDLE, which needs the cloner agent "
            + "(-javaagent) or --add-opens java.base/java.lang.invoke=ALL-UNNAMED.",
            field.getDeclaringClass().getName(), field.getName(), jdk
                ? "Open its package to the cloner with --add-opens JVM option (a package opened by the agent when the JVM "
                    + "runs is not enough) and, if the JVM denies the mutation, start it with "
                    + "--enable-final-field-mutation=ALL-UNNAMED"
                : "Allow it to the cloner with --enable-final-field-mutation=ALL-UNNAMED (or io.github.sugarcubes.cloner "
                    + "on the module path), add a copy constructor to the class with the build tools"), e);
    }

}
