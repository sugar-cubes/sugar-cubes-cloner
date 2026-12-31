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
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;

/**
 * Adapter of an instance field whose type is a value class, used instead of {@code Unsafe}: a var handle knows how the
 * JVM keeps the value in the field.
 *
 * @author Maxim Butov
 */
final class ValueFieldAdapterImpl extends VarHandleFieldAdapterImpl implements FinalFieldWriter {

    private final VarHandle handle;

    /**
     * Constructor.
     *
     * @param field instance field
     * @param trusted trusted lookup
     */
    ValueFieldAdapterImpl(Field field, MethodHandles.Lookup trusted) {
        this(ClonerExceptionUtils.replaceException(() -> trusted.unreflectVarHandle(field)));
    }

    private ValueFieldAdapterImpl(VarHandle handle) {
        super(handle);
        this.handle = handle;
    }

    @Override
    public MethodHandle setter(Class<?> target) {
        return handle.toMethodHandle(VarHandle.AccessMode.SET)
            .asType(MethodType.methodType(void.class, target, handle.varType()));
    }

}
