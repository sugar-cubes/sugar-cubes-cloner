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

import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.unsafe.UnsafeBridge;
import io.github.sugarcubes.cloner.util.Checks;

/**
 * Field adapter of a static field which uses {@code sun.misc.Unsafe}: reads and writes the field in its static base,
 * ignores the target. Does not need the field accessible.
 *
 * @author Maxim Butov
 */
public class UnsafeStaticFieldAdapterImpl implements FieldAdapter {

    private final UnsafeBridge unsafe;
    private final Object base;
    private final long offset;

    /**
     * Creates the adapter.
     *
     * @param unsafe unsafe
     * @param field static field
     */
    public UnsafeStaticFieldAdapterImpl(UnsafeBridge unsafe, Field field) {
        Checks.argNotNull(unsafe, "Unsafe");
        Checks.argNotNull(field, "Field");
        Checks.illegalArg(!Modifier.isStatic(field.getModifiers()), "Field %s is not static.", field);
        this.unsafe = unsafe;
        this.base = unsafe.staticFieldBase(field);
        this.offset = unsafe.staticFieldOffset(field);
    }

    @Override
    public <T> T getObject(Object target) throws Exception {
        return (T) unsafe.getObject(base, offset);
    }

    @Override
    public <T> void setObject(Object target, T value) throws Exception {
        unsafe.putObject(base, offset, value);
    }

    @Override
    public int getInt(Object target) throws Exception {
        return unsafe.getInt(base, offset);
    }

    @Override
    public void setInt(Object target, int value) throws Exception {
        unsafe.putInt(base, offset, value);
    }

    @Override
    public byte getByte(Object target) throws Exception {
        return unsafe.getByte(base, offset);
    }

    @Override
    public void setByte(Object target, byte value) throws Exception {
        unsafe.putByte(base, offset, value);
    }

    @Override
    public boolean getBoolean(Object target) throws Exception {
        return unsafe.getBoolean(base, offset);
    }

    @Override
    public void setBoolean(Object target, boolean value) throws Exception {
        unsafe.putBoolean(base, offset, value);
    }

    @Override
    public short getShort(Object target) throws Exception {
        return unsafe.getShort(base, offset);
    }

    @Override
    public void setShort(Object target, short value) throws Exception {
        unsafe.putShort(base, offset, value);
    }

    @Override
    public char getChar(Object target) throws Exception {
        return unsafe.getChar(base, offset);
    }

    @Override
    public void setChar(Object target, char value) throws Exception {
        unsafe.putChar(base, offset, value);
    }

    @Override
    public long getLong(Object target) throws Exception {
        return unsafe.getLong(base, offset);
    }

    @Override
    public void setLong(Object target, long value) throws Exception {
        unsafe.putLong(base, offset, value);
    }

    @Override
    public float getFloat(Object target) throws Exception {
        return unsafe.getFloat(base, offset);
    }

    @Override
    public void setFloat(Object target, float value) throws Exception {
        unsafe.putFloat(base, offset, value);
    }

    @Override
    public double getDouble(Object target) throws Exception {
        return unsafe.getDouble(base, offset);
    }

    @Override
    public void setDouble(Object target, double value) throws Exception {
        unsafe.putDouble(base, offset, value);
    }

}
