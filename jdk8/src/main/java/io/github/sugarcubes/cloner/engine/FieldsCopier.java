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
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.FieldsModel;
import io.github.sugarcubes.cloner.spi.InstanceAllocator;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.HotPath;
import io.github.sugarcubes.cloner.util.PrimitiveType;

/**
 * Copier of objects whose state is their fields. Gets from the low-level {@link FieldsModel} how to allocate an
 * instance and to read and write fields, and decides itself what to copy: applies the field policy, copies primitives,
 * references and clones, subscribes to clones being created right now.
 *
 * <p>The copier of a type copies the fields declared by the type and asks the copier of the super type for the
 * inherited ones.</p>
 *
 * @param <T> type
 * @author Maxim Butov
 */
public class FieldsCopier<T> extends TwoPhaseObjectCopier<T> {

    /**
     * Object allocator of the type, throws {@link ClonerException} if no allocator supports the type.
     */
    private final InstanceAllocator<T> allocator;

    /**
     * Copier of the super type, {@code null} if the super types have no fields to copy.
     */
    private final TwoPhaseObjectCopier<? super T> parent;

    /**
     * Copying of the fields declared by the type.
     */
    private final FieldStep[] steps;

    /**
     * Creates the copier.
     *
     * @param parent copier of the super type
     * @param model low-level model of the type
     * @param policy field copy policy
     * @param shallow shallow mode: references are copied as is
     */
    public FieldsCopier(TwoPhaseObjectCopier<?> parent, FieldsModel<T> model, CopyPolicy<Field> policy, boolean shallow) {
        this(parent, model, policy, FieldValues.NONE, shallow);
    }

    /**
     * Creates the copier.
     *
     * @param parent copier of the super type
     * @param model low-level model of the type
     * @param policy field copy policy
     * @param values values of fields, which have priority over the policy
     * @param shallow shallow mode: references are copied as is
     */
    @SuppressWarnings("unchecked")
    public FieldsCopier(TwoPhaseObjectCopier<?> parent, FieldsModel<T> model, CopyPolicy<Field> policy,
        FieldValues values, boolean shallow) {
        Class<T> type = model.getType();
        // abstract superclasses and classes without suitable allocator fail only if somebody tries to create them
        this.allocator = model.getAllocator().orElseGet(() -> () -> {
            throw new ClonerException(String.format("No instance allocator supports %s.", type.getName()));
        });
        this.parent = (TwoPhaseObjectCopier<? super T>) withFields(parent);
        CopyPolicy<Field> fieldPolicy = shallow ? CopyPolicy.compound(policy, CopyPolicy.original()) : policy;
        this.steps = Arrays.stream(model.getFields())
            .map(field -> FieldStep.of(model, field, fieldPolicy.getAction(field), values.valueOf(field)))
            .toArray(FieldStep[]::new);
    }

    /**
     * Skips a copier of a super type which has no fields to copy.
     *
     * @param parent copier of a super type or {@code null}
     * @return the nearest copier which copies fields, or {@code null}
     */
    public static TwoPhaseObjectCopier<?> withFields(TwoPhaseObjectCopier<?> parent) {
        return parent instanceof FieldsCopier && ((FieldsCopier<?>) parent).steps.length == 0
            ? ((FieldsCopier<?>) parent).parent
            : parent;
    }

    @HotPath
    @Override
    public T allocate(T original) throws Exception {
        return allocator.newInstance();
    }

    @HotPath
    @Override
    public void deepCopy(T original, T clone, CopyContext context) throws Exception {
        if (parent != null) {
            parent.deepCopy(original, clone, context);
        }
        for (FieldStep step : steps) {
            step.copy(original, clone, context);
        }
    }

    /**
     * Copying of one field. The kind is chosen once, copying is a single switch, so the field adapter call site sees
     * one adapter class of the toolset.
     */
    private static final class FieldStep {

        private static final int BOOLEAN = 0;
        private static final int BYTE = 1;
        private static final int CHAR = 2;
        private static final int SHORT = 3;
        private static final int INT = 4;
        private static final int LONG = 5;
        private static final int FLOAT = 6;
        private static final int DOUBLE = 7;
        private static final int NULL = 8;
        private static final int ORIGINAL = 9;
        private static final int CLONE = 10;
        private static final int VALUE = 11;

        private static final Map<PrimitiveType, Integer> PRIMITIVE_KINDS = primitiveKinds();

        private final FieldAdapter adapter;

        private final int kind;

        /**
         * Field and supplier of its value for {@link #VALUE}.
         */
        private final Field field;

        private final Supplier<?> value;

        private FieldStep(FieldAdapter adapter, int kind) {
            this(adapter, kind, null, null);
        }

        private FieldStep(FieldAdapter adapter, int kind, Field field, Supplier<?> value) {
            this.adapter = adapter;
            this.kind = kind;
            this.field = field;
            this.value = value;
        }

        /**
         * Creates the step for the field.
         *
         * @param model fields model
         * @param field field
         * @param action action of the field
         * @param value supplier of the value of the field, or {@code null}
         * @return step
         */
        static FieldStep of(FieldsModel<?> model, Field field, CopyAction action, Supplier<?> value) {
            if (value != null) {
                return new FieldStep(adapter(model, field), VALUE, field, value);
            }
            switch (action) {
                case CLEAR:
                    if (field.getType().isPrimitive()) {
                        Object zero = PrimitiveType.defaultValue(field.getType());
                        return new FieldStep(adapter(model, field), VALUE, field, () -> zero);
                    }
                    return new FieldStep(adapter(model, field), NULL);
                case ORIGINAL:
                case DEFAULT:
                    if (field.getType().isPrimitive()) {
                        return new FieldStep(adapter(model, field), primitiveKind(field.getType()));
                    }
                    return new FieldStep(adapter(model, field), action == CopyAction.ORIGINAL ? ORIGINAL : CLONE);
                default:
                    throw Checks.mustNotHappen();
            }
        }

        private static FieldAdapter adapter(FieldsModel<?> model, Field field) {
            return model.adapter(field).orElseThrow(() -> new ClonerException(String.format("Cannot access field %s: "
                + "open its package to the cloner with --add-opens JVM option, start the JVM with the cloner agent "
                + "(-javaagent), which opens it, or use a toolset with Unsafe field access, if the JVM allows the "
                + "memory access of Unsafe.", field)));
        }

        private static int primitiveKind(Class<?> type) {
            return PRIMITIVE_KINDS.get(PrimitiveType.of(type));
        }

        private static Map<PrimitiveType, Integer> primitiveKinds() {
            Map<PrimitiveType, Integer> kinds = new EnumMap<>(PrimitiveType.class);
            kinds.put(PrimitiveType.BOOLEAN, BOOLEAN);
            kinds.put(PrimitiveType.BYTE, BYTE);
            kinds.put(PrimitiveType.CHAR, CHAR);
            kinds.put(PrimitiveType.SHORT, SHORT);
            kinds.put(PrimitiveType.INT, INT);
            kinds.put(PrimitiveType.LONG, LONG);
            kinds.put(PrimitiveType.FLOAT, FLOAT);
            kinds.put(PrimitiveType.DOUBLE, DOUBLE);
            return Collections.unmodifiableMap(kinds);
        }

        @HotPath("every field of every object copied by fields")
        @SuppressWarnings("checkstyle:CyclomaticComplexity")
        void copy(Object original, Object clone, CopyContext context) throws Exception {
            FieldAdapter adapter = this.adapter;
            switch (kind) {
                case BOOLEAN:
                    adapter.setBoolean(clone, adapter.getBoolean(original));
                    break;
                case BYTE:
                    adapter.setByte(clone, adapter.getByte(original));
                    break;
                case CHAR:
                    adapter.setChar(clone, adapter.getChar(original));
                    break;
                case SHORT:
                    adapter.setShort(clone, adapter.getShort(original));
                    break;
                case INT:
                    adapter.setInt(clone, adapter.getInt(original));
                    break;
                case LONG:
                    adapter.setLong(clone, adapter.getLong(original));
                    break;
                case FLOAT:
                    adapter.setFloat(clone, adapter.getFloat(original));
                    break;
                case DOUBLE:
                    adapter.setDouble(clone, adapter.getDouble(original));
                    break;
                case NULL:
                    adapter.setObject(clone, null);
                    break;
                case ORIGINAL:
                    adapter.setObject(clone, adapter.getObject(original));
                    break;
                case CLONE:
                    copyReference(original, clone, context);
                    break;
                case VALUE:
                    FieldValues.write(adapter, field, clone, FieldValues.check(field, value.get()));
                    break;
                default:
                    throw Checks.mustNotHappen();
            }
        }

        @HotPath
        private void copyReference(Object original, Object clone, CopyContext context) throws Exception {
            Object value = adapter.getObject(original);
            Object copy = context.copyNow(value);
            if (copy != CopyContext.PENDING) {
                adapter.setObject(clone, copy);
            }
            else {
                context.subscribe(value, later -> adapter.setObject(clone, later));
            }
        }

    }

}
