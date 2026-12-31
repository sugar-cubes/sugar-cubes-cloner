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
package io.github.sugarcubes.cloner.platform;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;

import io.github.sugarcubes.cloner.fields.FinalFieldWriter;
import io.github.sugarcubes.cloner.unsafe.UnsafeBridge;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;

/**
 * Adapter of a field declared by a value class, for the ordinary classes which extend an abstract value class. The JVM
 * takes such a field as written before the constructor of {@code Object}: neither the reflection nor a var handle of
 * the trusted lookup writes it, and {@code sun.misc.Unsafe} does not give its offset. It is read by a var handle and
 * written by {@code jdk.internal.misc.Unsafe}, called by the trusted lookup, so its package need not be exported.
 *
 * @author Maxim Butov
 */
final class StrictFieldAdapterImpl extends VarHandleFieldAdapterImpl implements FinalFieldWriter {

    /**
     * Method handles of {@code jdk.internal.misc.Unsafe}, bound to its instance.
     */
    private static final class InternalUnsafe {

        private final MethodHandles.Lookup trusted;

        private final Class<?> type;

        private final Object unsafe;

        InternalUnsafe(MethodHandles.Lookup trusted) throws Throwable {
            this.trusted = trusted;
            this.type = Class.forName("jdk.internal.misc.Unsafe");
            this.unsafe = trusted.findStatic(type, "getUnsafe", MethodType.methodType(type)).invoke();
        }

        MethodHandle find(String name, Class<?> result, Class<?>... parameters) throws ReflectiveOperationException {
            return trusted.findVirtual(type, name, MethodType.methodType(result, parameters)).bindTo(unsafe);
        }

    }

    /**
     * Writes the field, {@code (Object, type of the field)void}.
     */
    private final MethodHandle setter;

    /**
     * Constructor.
     *
     * @param field instance field declared by a value class
     * @param handle var handle of the field
     * @param trusted trusted lookup
     */
    StrictFieldAdapterImpl(Field field, VarHandle handle, MethodHandles.Lookup trusted) {
        super(handle);
        this.setter = ClonerExceptionUtils.replaceException(() -> newSetter(field, new InternalUnsafe(trusted)));
    }

    /**
     * Tells whether the instance field is declared by a value class: a var handle of the trusted lookup writes the
     * other ones, also final.
     *
     * @param handle var handle of the field, of the trusted lookup
     * @return {@code true} if the handle cannot write the field
     */
    static boolean isStrict(VarHandle handle) {
        return !handle.isAccessModeSupported(VarHandle.AccessMode.SET);
    }

    private static MethodHandle newSetter(Field field, InternalUnsafe unsafe) throws Throwable {
        Class<?> type = field.getType();
        long offset = (long) unsafe.find("objectFieldOffset", long.class, Field.class).invoke(field);
        int layout = (int) unsafe.find("fieldLayout", int.class, Field.class).invoke(field);
        if (layout != UnsafeBridge.NON_FLAT_LAYOUT) {
            MethodHandle put =
                unsafe.find("putFlatValue", void.class, Object.class, long.class, int.class, Class.class, Object.class);
            return MethodHandles.insertArguments(put, 1, offset, layout, type).asType(setterType(Object.class, type));
        }
        Class<?> valueType = type.isPrimitive() ? type : Object.class;
        String name = type.isPrimitive()
            ? "put" + Character.toUpperCase(type.getName().charAt(0)) + type.getName().substring(1) : "putReference";
        MethodHandle put = unsafe.find(name, void.class, Object.class, long.class, valueType);
        return MethodHandles.insertArguments(put, 1, offset).asType(setterType(Object.class, type));
    }

    private static MethodType setterType(Class<?> target, Class<?> type) {
        return MethodType.methodType(void.class, target, type);
    }

    @Override
    public MethodHandle setter(Class<?> target) {
        return setter.asType(setterType(target, setter.type().parameterType(1)));
    }

    /**
     * Writes the value, boxed if it is primitive.
     */
    private void set(Object target, Object value) {
        ClonerExceptionUtils.replaceException(() -> setter.invoke(target, value));
    }

    @Override
    public <T> void setObject(Object target, T value) {
        set(target, value);
    }

    @Override
    public void setInt(Object target, int value) {
        set(target, value);
    }

    @Override
    public void setByte(Object target, byte value) {
        set(target, value);
    }

    @Override
    public void setBoolean(Object target, boolean value) {
        set(target, value);
    }

    @Override
    public void setShort(Object target, short value) {
        set(target, value);
    }

    @Override
    public void setChar(Object target, char value) {
        set(target, value);
    }

    @Override
    public void setLong(Object target, long value) {
        set(target, value);
    }

    @Override
    public void setFloat(Object target, float value) {
        set(target, value);
    }

    @Override
    public void setDouble(Object target, double value) {
        set(target, value);
    }

}
