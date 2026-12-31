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
package io.github.sugarcubes.cloner.engine;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.util.CloneChecks;

/**
 * Finds the field which a clone does not fit, after a {@link ClassCastException} of generated code: a generated copier
 * and a copy constructor write a field by an unchecked copy and a cast of the JVM, which does not name the field.
 *
 * @author Maxim Butov
 */
final class FieldMismatch {

    private FieldMismatch() {
    }

    /**
     * Returns the exception which names the field, or the given one if the fields fit: it comes from the code of the
     * user, called while a field was copied. The fields are written in their order, the fields of the superclass first,
     * so the field in question is still {@code null} in the clone.
     *
     * @param context copy context
     * @param slot slot of the object whose fields are copied
     * @param failure exception
     * @return exception to throw
     */
    // whatever prevents the search, the failure itself is what has happened
    @SuppressWarnings("checkstyle:IllegalCatch")
    static RuntimeException explain(AbstractCopyContext context, CloneSlot slot, ClassCastException failure) {
        if (slot.getClone() == null) {
            return failure;
        }
        try {
            for (Field field : fields(slot.original.getClass())) {
                CloneSlot value = notWritten(context, slot, field);
                if (value != null && value.isFailed()) {
                    // the exception comes from the copying of the value
                    return failure;
                }
                if (value != null && !CloneChecks.fits(field, value.getClone())) {
                    return CloneChecks.doesNotFit(field, value.getClone(), failure);
                }
            }
        }
        catch (Exception | LinkageError e) {
            failure.addSuppressed(e);
        }
        return failure;
    }

    /**
     * Returns the reference fields of the instance in the order in which they are copied.
     */
    private static List<Field> fields(Class<?> type) {
        List<Field> fields = type.getSuperclass() == null ? new ArrayList<>() : fields(type.getSuperclass());
        for (Field field : type.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) && !field.getType().isPrimitive()) {
                fields.add(field);
            }
        }
        return fields;
    }

    /**
     * Returns the slot of the value of the field if the value is copied and the field of the clone is not written.
     */
    private static CloneSlot notWritten(AbstractCopyContext context, CloneSlot slot, Field field) throws Exception {
        Optional<FieldAdapter> adapter = context.holeFields().reader(field);
        if (!adapter.isPresent()) {
            return null;
        }
        Object value = adapter.get().getObject(slot.original);
        return value == null || adapter.get().getObject(slot.getClone()) != null ? null : context.slotOf(value);
    }

}
