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

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Optional;

import io.github.sugarcubes.cloner.fields.StaticReferenceReader;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.FieldAdapterFactory;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;

/**
 * Factory of {@link VarHandleFieldAdapterImpl}, with the trusted lookup read by reflection. The class is not
 * initialized, with a {@link LinkageError}, if the lookup cannot be read so.
 *
 * @author Maxim Butov
 */
final class VarHandleFieldAdapters {

    /**
     * Factory of the adapters. The var handle of a static field takes no target: a static reference field gets an
     * adapter which only reads it, for the constants of classes, other static fields get none.
     */
    static final FieldAdapterFactory FACTORY = field -> Modifier.isStatic(field.getModifiers())
        ? staticReader(field) : Optional.of(instanceAdapter(field));

    private static final MethodHandles.Lookup LOOKUP = JdkPlatform.current().lowLevelAccess().trustedLookup();

    private static Optional<FieldAdapter> staticReader(Field field) {
        if (field.getType().isPrimitive()) {
            return Optional.empty();
        }
        VarHandle handle = varHandle(field);
        return Optional.of(new StaticReferenceReader(() -> handle.get()));
    }

    private static FieldAdapter instanceAdapter(Field field) {
        VarHandle handle = varHandle(field);
        return StrictFieldAdapterImpl.isStrict(handle) ? new StrictFieldAdapterImpl(field, handle, LOOKUP)
            : new VarHandleFieldAdapterImpl(handle);
    }

    private static VarHandle varHandle(Field field) {
        return ClonerExceptionUtils.replaceException(() -> LOOKUP.unreflectVarHandle(field));
    }

    private VarHandleFieldAdapters() {
    }

}
