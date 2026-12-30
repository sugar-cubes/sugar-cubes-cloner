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
package io.github.sugarcubes.cloner.generation;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.fields.UnsafeFieldAdapterImpl;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.FieldsModel;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.ClassUtils;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;

/**
 * Plan of the copier class of a type: how each declared field is copied, with the field policy applied, which final
 * fields are written by setters and which by field adapters, which fields are filled later; {@link CopierTemplate}
 * writes the class by the plan.
 *
 * @author Maxim Butov
 */
final class CopierPlan {

    private final Class<?> type;

    private final List<FieldPlan> fields = new ArrayList<>();

    private final List<FieldAdapter> adapters = new ArrayList<>();

    private final List<Field> finalFields = new ArrayList<>();

    private final List<FieldPlan> holes = new ArrayList<>();

    /**
     * Static final reference fields declared by the type, read by {@code staticValues}.
     */
    private final List<Field> staticFields = new ArrayList<>();

    /**
     * Setters of final fields: method handles in static final fields, read from the class data.
     */
    private final List<Setter> setters = new ArrayList<>();

    /**
     * Actions of the declared fields in their order and how final fields are written: the class file and its class
     * data depend on nothing else of the type.
     */
    private final StringBuilder signature = new StringBuilder();

    /**
     * Plans the copying of the fields declared by the type.
     *
     * @param model fields model of the type
     * @param policy field policy
     * @param finalSetters how final fields with values known at once are written
     */
    CopierPlan(FieldsModel<?> model, CopyPolicy<Field> policy, FinalSetters finalSetters) {
        this.type = model.getType();
        for (Field field : model.getFields()) {
            CopyAction action = policy.getAction(field);
            signature.append(action.name().charAt(0));
            // cleared primitive fields and values of fields are written by the copier by fields
            Checks.illegalArg(action == CopyAction.CLEAR && field.getType().isPrimitive(),
                "Generated copiers do not clear primitive field %s.", field);
            FieldPlan plan = new FieldPlan(field, action);
            Setter setter = plan.isFinal && !plan.isHole() ? setter(model, field, finalSetters) : null;
            if (setter != null) {
                plan.setter = setters.size();
                setters.add(setter);
                signature.append(setter.kind);
            }
            else if (plan.isFinal) {
                plan.index = adapters.size();
                finalFields.add(field);
                adapters.add(model.adapter(field)
                    .orElseThrow(() -> ClonerExceptionUtils.inaccessibleField("access", field)));
            }
            else if (plan.isHole()) {
                plan.index = holes.size();
                holes.add(plan);
            }
            fields.add(plan);
        }
        for (Field field : type.getDeclaredFields()) {
            if (ClassUtils.isStaticReference(field)) {
                staticFields.add(field);
            }
        }
    }

    /**
     * How final fields with values known at once are written, if not by their field adapters.
     */
    enum FinalSetters {

        /**
         * By their field adapters.
         */
        NONE,

        /**
         * By setters of the fields made accessible, before JDK 26.
         */
        UNREFLECTED,

        /**
         * By the setters of their {@code Unsafe} field adapters, which the JVM does not check: on JDK 26+ a setter of a
         * final field is a mutation by deep reflection (JEP 500). Fields with other adapters are written by them.
         */
        UNSAFE,

    }

    /**
     * Setter of a final field.
     */
    private static final class Setter {

        /**
         * Letter of the signature: the class data of copiers with the same signature must be the same.
         */
        final char kind;

        final Create create;

        Setter(char kind, Create create) {
            this.kind = kind;
            this.create = create;
        }

        /**
         * Creates the method handle.
         */
        @FunctionalInterface
        interface Create {

            MethodHandle create() throws IllegalAccessException;

        }

    }

    private static Setter setter(FieldsModel<?> model, Field field, FinalSetters finalSetters) {
        switch (finalSetters) {
            case NONE:
                return null;
            case UNREFLECTED:
                return new Setter('r', () -> MethodHandles.lookup().unreflectSetter(field));
            case UNSAFE:
                return model.adapter(field)
                    .filter(UnsafeFieldAdapterImpl.class::isInstance)
                    .map(adapter -> new Setter('u', () -> ((UnsafeFieldAdapterImpl) adapter).setter(model.getType())))
                    .orElse(null);
            default:
                throw Checks.mustNotHappen();
        }
    }

    /**
     * Creates the setters of final fields, in the order of the class data.
     *
     * @return method handles
     * @throws IllegalAccessException if a field is not accessible
     */
    List<MethodHandle> setters() throws IllegalAccessException {
        List<MethodHandle> handles = new ArrayList<>();
        for (Setter setter : setters) {
            handles.add(setter.create.create());
        }
        return handles;
    }

    /**
     * Returns the actions of the declared fields: copiers of the type with the same signature are the same class.
     *
     * @return one letter of the action per field, followed by the kind of the setter of a final field
     */
    String signature() {
        return signature.toString();
    }

    /**
     * Tells whether the type has fields to copy.
     *
     * @return {@code true} if there is nothing to copy
     */
    boolean isEmpty() {
        return fields.isEmpty();
    }

    /**
     * Returns the adapters of the final fields for the constructor of the generated class.
     *
     * @return adapters
     */
    FieldAdapter[] adapters() {
        return adapters.toArray(new FieldAdapter[0]);
    }

    /**
     * Returns the fields of the {@link #adapters()}, in the same order.
     *
     * @return final fields
     */
    Field[] finalFields() {
        return finalFields.toArray(new Field[0]);
    }

    /**
     * Returns the copied type.
     *
     * @return type
     */
    Class<?> type() {
        return type;
    }

    /**
     * Returns the plans of the declared fields in their order.
     *
     * @return fields
     */
    List<FieldPlan> fields() {
        return Collections.unmodifiableList(fields);
    }

    /**
     * Returns the non-final reference fields filled later, in the order of their indexes.
     *
     * @return fields
     */
    List<FieldPlan> holes() {
        return Collections.unmodifiableList(holes);
    }

    /**
     * Returns the static final reference fields declared by the type.
     *
     * @return fields
     */
    List<Field> staticFields() {
        return Collections.unmodifiableList(staticFields);
    }

    /**
     * Returns the number of the setters of final fields.
     *
     * @return number of setters
     */
    int setterCount() {
        return setters.size();
    }

    /**
     * Copying of one field.
     */
    static final class FieldPlan {

        final Field field;

        final CopyAction action;

        final String descriptor;

        final boolean isFinal;

        /**
         * Index of the adapter of a final field or of the hole of a non-final one.
         */
        int index;

        /**
         * Index of the setter of a final field, {@code -1} if it is written by an adapter.
         */
        int setter = -1;

        FieldPlan(Field field, CopyAction action) {
            this.field = field;
            this.action = action;
            this.descriptor = Descriptors.descriptor(field.getType());
            this.isFinal = Modifier.isFinal(field.getModifiers());
        }

        /**
         * Tells whether the field gets the clone of its value, maybe later.
         */
        boolean isHole() {
            return action == CopyAction.DEFAULT && !field.getType().isPrimitive();
        }

    }

}
