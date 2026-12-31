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

import io.github.sugarcubes.cloner.unsafe.UnsafeBridge;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * {@link UnsafeFieldAdapterImpl} of a field which holds the value of a value class itself, not a reference.
 *
 * @author Maxim Butov
 */
final class UnsafeFlatFieldAdapterImpl extends UnsafeFieldAdapterImpl {

    private final UnsafeBridge unsafe;
    private final Class<?> type;
    private final long offset;
    private final int layout;

    UnsafeFlatFieldAdapterImpl(UnsafeBridge unsafe, Field field) {
        super(unsafe, field);
        this.unsafe = unsafe;
        this.type = field.getType();
        this.offset = unsafe.objectFieldOffset(field);
        this.layout = unsafe.fieldLayout(field);
    }

    @Override
    public MethodHandle setter(Class<?> target) {
        MethodType putType =
            MethodType.methodType(void.class, Object.class, long.class, int.class, Class.class, Object.class);
        MethodHandle put = ClonerExceptionUtils.replaceException(
            () -> MethodHandles.lookup().findVirtual(UnsafeBridge.class, "putFlatValue", putType));
        return MethodHandles.insertArguments(put.bindTo(unsafe), 1, offset, layout, type)
            .asType(MethodType.methodType(void.class, target, type));
    }

    @HotPath
    @Override
    @SuppressWarnings("unchecked")
    public <T> T getObject(Object target) {
        return (T) unsafe.getFlatValue(target, offset, layout, type);
    }

    @HotPath
    @Override
    public <T> void setObject(Object target, T value) {
        unsafe.putFlatValue(target, offset, layout, type, value);
    }

}
