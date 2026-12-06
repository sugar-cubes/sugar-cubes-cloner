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

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Optional;

import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.FieldAdapterFactory;
import io.github.sugarcubes.cloner.unsafe.UnsafeBridge;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Field adapter which uses {@link UnsafeBridge}: reads and writes fields by offset, without access checks.
 *
 * @author Maxim Butov
 */
public class UnsafeFieldAdapterImpl implements FieldAdapter {

    /**
     * Returns factory of adapters which use the Unsafe bridge.
     *
     * @param unsafe Unsafe bridge
     * @return field adapter factory
     */
    public static FieldAdapterFactory factory(UnsafeBridge unsafe) {
        return field -> {
            try {
                return Optional.of(Modifier.isStatic(field.getModifiers())
                    ? new UnsafeStaticFieldAdapterImpl(unsafe, field)
                    : new UnsafeFieldAdapterImpl(unsafe, field));
            }
            catch (UnsupportedOperationException e) {
                // sun.misc.Unsafe refuses fields of records and hidden classes
                return Optional.empty();
            }
        };
    }

    private final UnsafeBridge unsafe;
    private final Field field;
    private final long offset;

    /**
     * Constructor.
     *
     * @param unsafe Unsafe bridge
     * @param field field
     */
    public UnsafeFieldAdapterImpl(UnsafeBridge unsafe, Field field) {
        Checks.argNotNull(unsafe, "Unsafe");
        Checks.argNotNull(field, "Field");
        this.unsafe = unsafe;
        this.field = field;
        this.offset = unsafe.objectFieldOffset(field);
    }

    /**
     * Returns the method handle which writes the field, {@code (target, value)void}: {@code put<Type>} of the bridge
     * with the bridge and the offset bound. Kept as a constant, e.g. by a generated copier, it compiles to the write of
     * {@code Unsafe}.
     *
     * @param target type of the target, the class declaring the field or its subclass
     * @return method handle
     */
    public MethodHandle setter(Class<?> target) {
        Class<?> type = field.getType();
        Class<?> valueType = type.isPrimitive() ? type : Object.class;
        String name = type.isPrimitive()
            ? "put" + Character.toUpperCase(type.getName().charAt(0)) + type.getName().substring(1)
            : "putObject";
        MethodHandle put = ClonerExceptionUtils.replaceException(() -> MethodHandles.lookup().findVirtual(
            UnsafeBridge.class, name, MethodType.methodType(void.class, Object.class, long.class, valueType)));
        return MethodHandles.insertArguments(put.bindTo(unsafe), 1, offset)
            .asType(MethodType.methodType(void.class, target, type));
    }

    @HotPath
    @Override
    public <T> T getObject(Object target) throws Exception {
        return (T) unsafe.getObject(target, offset);
    }

    @HotPath
    @Override
    public <T> void setObject(Object target, T value) throws Exception {
        unsafe.putObject(target, offset, value);
    }

    @HotPath
    @Override
    public int getInt(Object target) throws Exception {
        return unsafe.getInt(target, offset);
    }

    @HotPath
    @Override
    public void setInt(Object target, int value) throws Exception {
        unsafe.putInt(target, offset, value);
    }

    @HotPath
    @Override
    public byte getByte(Object target) throws Exception {
        return unsafe.getByte(target, offset);
    }

    @HotPath
    @Override
    public void setByte(Object target, byte value) throws Exception {
        unsafe.putByte(target, offset, value);
    }

    @HotPath
    @Override
    public boolean getBoolean(Object target) throws Exception {
        return unsafe.getBoolean(target, offset);
    }

    @HotPath
    @Override
    public void setBoolean(Object target, boolean value) throws Exception {
        unsafe.putBoolean(target, offset, value);
    }

    @HotPath
    @Override
    public short getShort(Object target) throws Exception {
        return unsafe.getShort(target, offset);
    }

    @HotPath
    @Override
    public void setShort(Object target, short value) throws Exception {
        unsafe.putShort(target, offset, value);
    }

    @HotPath
    @Override
    public char getChar(Object target) throws Exception {
        return unsafe.getChar(target, offset);
    }

    @HotPath
    @Override
    public void setChar(Object target, char value) throws Exception {
        unsafe.putChar(target, offset, value);
    }

    @HotPath
    @Override
    public long getLong(Object target) throws Exception {
        return unsafe.getLong(target, offset);
    }

    @HotPath
    @Override
    public void setLong(Object target, long value) throws Exception {
        unsafe.putLong(target, offset, value);
    }

    @HotPath
    @Override
    public float getFloat(Object target) throws Exception {
        return unsafe.getFloat(target, offset);
    }

    @HotPath
    @Override
    public void setFloat(Object target, float value) throws Exception {
        unsafe.putFloat(target, offset, value);
    }

    @HotPath
    @Override
    public double getDouble(Object target) throws Exception {
        return unsafe.getDouble(target, offset);
    }

    @HotPath
    @Override
    public void setDouble(Object target, double value) throws Exception {
        unsafe.putDouble(target, offset, value);
    }

}
