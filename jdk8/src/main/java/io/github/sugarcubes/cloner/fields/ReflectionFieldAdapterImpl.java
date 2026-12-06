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

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.FieldAdapterFactory;
import io.github.sugarcubes.cloner.spi.Reflection;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.HotPath;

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
        Checks.argNotNull(field, "Field");
        this.field = field;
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
        return new ClonerException(String.format("The JVM denies writing the final field %s.%s by reflection. Allow "
            + "it to the cloner with --enable-final-field-mutation=ALL-UNNAMED (or io.github.sugarcubes.cloner on the "
            + "module path), add a copy constructor to the class with the build tools, or choose another field "
            + "access, e.g. FieldAccess.UNSAFE.", field.getDeclaringClass().getName(), field.getName()), e);
    }

}
