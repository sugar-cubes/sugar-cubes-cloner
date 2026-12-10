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
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;
import io.github.sugarcubes.cloner.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.bytecode.CodeEmitter;
import io.github.sugarcubes.cloner.bytecode.CodeLabel;
import io.github.sugarcubes.cloner.bytecode.FieldSpec;
import io.github.sugarcubes.cloner.bytecode.MethodSpec;
import io.github.sugarcubes.cloner.generation.CopierPlan.FieldPlan;
import io.github.sugarcubes.cloner.spi.FieldAdapter;
import io.github.sugarcubes.cloner.spi.InstanceAllocator;

/**
 * Writer of the copier class of a type by its {@link CopierPlan}, a subclass of {@link GeneratedFieldsCopier}: the
 * same copying as {@code engine.FieldsCopier}, with the field policy applied when the class is generated.
 *
 * <p>Local variables of {@code copyFields}: 0 - the copier, 1 - original, 2 - clone, 3 - copy context, 4 - copy of
 * a value. Local
 * variables of {@code setField}: 0 - the copier, 1 - field index, 2 - target, 3 - value.</p>
 *
 * @author Maxim Butov
 */
final class CopierTemplate {

    /**
     * Suffix of the generated class name.
     */
    private static final String SUFFIX = "$$Copier";

    private static final String SUPER = Descriptors.internalName(GeneratedFieldsCopier.class);

    private static final String CONSTRUCTOR = "<init>";

    /**
     * Type of the constructor of the generated class and of {@link GeneratedFieldsCopier}.
     */
    static final MethodType CONSTRUCTOR_TYPE = MethodType.methodType(void.class, InstanceAllocator.class,
        TwoPhaseObjectCopier.class, FieldAdapter[].class);

    private static final String CONSTRUCTOR_DESCRIPTOR = CONSTRUCTOR_TYPE.toMethodDescriptorString();

    private static final String SET_FINAL = "setFinal";

    private static final String METHOD_HANDLE = "java/lang/invoke/MethodHandle";

    private static final String METHOD_HANDLE_DESCRIPTOR = Descriptors.descriptor(MethodHandle.class);

    private static final String METHOD_HANDLES = "java/lang/invoke/MethodHandles";

    private static final String SETTER = "$setter";

    /**
     * Synthetic access flag, not in {@link Modifier}.
     */
    private static final int SYNTHETIC = 0x1000;

    private static final int ORIGINAL = 1;
    private static final int CLONE = 2;
    private static final int CONTEXT = 3;

    private static final int COPY = 4;
    private static final int INDEX = 1;
    private static final int TARGET = 2;
    private static final int VALUE = 3;

    private final CopierPlan plan;

    private final Class<?> type;

    private final String owner;

    /**
     * Internal name of the generated class, in the package of the type.
     */
    private final String className;

    /**
     * Creates the template of the plan.
     *
     * @param plan plan of the copier class
     */
    CopierTemplate(CopierPlan plan) {
        this.plan = plan;
        this.type = plan.type();
        this.owner = Descriptors.internalName(type);
        this.className = owner + SUFFIX;
    }

    /**
     * Writes the class.
     *
     * @param backend bytecode backend
     * @param version class file version
     * @return class file, or empty if a method does not fit a class file (a class of thousands of fields)
     */
    Optional<byte[]> write(BytecodeBackend backend, int version) {
        String copyFields = Descriptors.method(void.class, Object.class, Object.class, CopyContext.class);
        String setField = Descriptors.method(void.class, int.class, Object.class, Object.class);
        List<MethodSpec> methods = new ArrayList<>(Arrays.asList(
            new MethodSpec(Modifier.PUBLIC, CONSTRUCTOR, CONSTRUCTOR_DESCRIPTOR, this::constructor),
            new MethodSpec(Modifier.PROTECTED, "copyFields", copyFields, this::copyFields),
            new MethodSpec(Modifier.PROTECTED, "setField", setField, this::setField)
        ));
        if (!plan.staticFields().isEmpty()) {
            methods.add(new MethodSpec(Modifier.PUBLIC, "staticValues", Descriptors.method(Object[].class),
                this::staticValues));
        }
        List<FieldSpec> setterFields = new ArrayList<>();
        for (int i = 0; i < plan.setterCount(); i++) {
            setterFields.add(new FieldSpec(Modifier.PRIVATE | Modifier.STATIC | Modifier.FINAL | SYNTHETIC, SETTER + i,
                METHOD_HANDLE_DESCRIPTOR));
        }
        if (plan.setterCount() > 0) {
            methods.add(new MethodSpec(Modifier.STATIC, "<clinit>", "()V", this::staticInitializer));
        }
        if (!methods.stream().allMatch(MethodSpec::fitsClassFile)) {
            return Optional.empty();
        }
        return Optional.of(backend.write(version, className, SUPER, setterFields, methods));
    }

    /**
     * {@code return new Object[] {Type.FIELD0, Type.FIELD1, ...}}.
     */
    private void staticValues(CodeEmitter code) {
        List<Field> staticFields = plan.staticFields();
        code.pushInt(staticFields.size());
        code.newArray("java/lang/Object");
        for (int i = 0; i < staticFields.size(); i++) {
            Field field = staticFields.get(i);
            code.dup();
            code.pushInt(i);
            code.getStatic(owner, field.getName(), Descriptors.descriptor(field.getType()));
            code.storeArrayElement();
        }
        code.returnReference();
    }

    /**
     * {@code $setter<i> = MethodHandles.classDataAt(MethodHandles.lookup(), "_", MethodHandle.class, i)}.
     */
    private void staticInitializer(CodeEmitter code) {
        String classDataAt = "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/Class;I)"
            + "Ljava/lang/Object;";
        for (int i = 0; i < plan.setterCount(); i++) {
            code.invokeStatic(METHOD_HANDLES, "lookup", "()Ljava/lang/invoke/MethodHandles$Lookup;");
            code.loadString("_");
            code.loadClass(METHOD_HANDLE);
            code.pushInt(i);
            code.invokeStatic(METHOD_HANDLES, "classDataAt", classDataAt);
            code.checkCast(METHOD_HANDLE);
            code.putStatic(className, SETTER + i, METHOD_HANDLE_DESCRIPTOR);
        }
        code.returnVoid();
    }

    private void constructor(CodeEmitter code) {
        code.loadReference(0);
        code.loadReference(1);
        code.loadReference(2);
        code.loadReference(VALUE);
        code.invokeSpecial(SUPER, CONSTRUCTOR, CONSTRUCTOR_DESCRIPTOR);
        code.returnVoid();
    }

    private void copyFields(CodeEmitter code) {
        for (FieldPlan field : plan.fields()) {
            if (field.isFinal) {
                copyFinal(code, field);
            }
            else {
                copyDirect(code, field);
            }
        }
        code.returnVoid();
    }

    /**
     * Non-final field: {@code clone.f = original.f}, {@code null} or the copy of the value.
     */
    private void copyDirect(CodeEmitter code, FieldPlan field) {
        if (field.isHole()) {
            copyHole(code, field);
            return;
        }
        loadTyped(code, CLONE);
        if (field.action == CopyAction.CLEAR) {
            code.pushNull();
        }
        else {
            readOriginal(code, field);
        }
        code.putField(owner, field.field.getName(), field.descriptor);
    }

    /**
     * Non-final reference field: {@code copy = copyReference(...); if (copy != null) clone.f = copy}. The field of the
     * new clone is {@code null} already; a clone created later is written by {@code setField}, maybe by another thread
     * before {@code copyReference} returns, and must not be overwritten.
     */
    private void copyHole(CodeEmitter code, FieldPlan field) {
        code.loadReference(0);
        code.loadReference(CONTEXT);
        readOriginal(code, field);
        code.loadReference(CLONE);
        code.pushInt(field.index);
        code.invokeVirtual(SUPER, "copyReference",
            Descriptors.method(Object.class, CopyContext.class, Object.class, Object.class, int.class));
        code.storeReference(COPY);
        code.loadReference(COPY);
        CodeLabel skip = code.newLabel();
        code.ifNull(skip);
        loadTyped(code, CLONE);
        code.loadReference(COPY);
        code.checkCast(Descriptors.castType(field.field.getType()));
        code.putField(owner, field.field.getName(), field.descriptor);
        code.bind(skip);
    }

    /**
     * Final field: written by its setter, {@code $setter<i>.invokeExact((Type) clone, value)}, or by the adapter with
     * the given index.
     */
    private void copyFinal(CodeEmitter code, FieldPlan field) {
        if (field.setter >= 0) {
            code.getStatic(className, SETTER + field.setter, METHOD_HANDLE_DESCRIPTOR);
            loadTyped(code, CLONE);
            if (field.action == CopyAction.CLEAR) {
                code.pushNull();
            }
            else {
                readOriginal(code, field);
            }
            code.invokeVirtual(METHOD_HANDLE, "invokeExact", Descriptors.method(void.class, type, field.field.getType()));
            return;
        }
        code.loadReference(0);
        if (field.isHole()) {
            code.loadReference(CONTEXT);
            readOriginal(code, field);
            code.loadReference(CLONE);
            code.pushInt(field.index);
            code.invokeVirtual(SUPER, "copyFinalReference",
                Descriptors.method(void.class, CopyContext.class, Object.class, Object.class, int.class));
            return;
        }
        Class<?> valueType = field.field.getType().isPrimitive() ? field.field.getType() : Object.class;
        code.pushInt(field.index);
        code.loadReference(CLONE);
        if (field.action == CopyAction.CLEAR) {
            code.pushNull();
        }
        else {
            readOriginal(code, field);
        }
        code.invokeVirtual(SUPER, SET_FINAL + setterSuffix(valueType),
            Descriptors.method(void.class, int.class, Object.class, valueType));
    }

    private void readOriginal(CodeEmitter code, FieldPlan field) {
        loadTyped(code, ORIGINAL);
        code.getField(owner, field.field.getName(), field.descriptor);
    }

    private void loadTyped(CodeEmitter code, int slot) {
        code.loadReference(slot);
        code.checkCast(owner);
    }

    /**
     * {@code switch (index)} setting the non-final reference fields filled later.
     */
    private void setField(CodeEmitter code) {
        List<FieldPlan> holes = plan.holes();
        if (!holes.isEmpty()) {
            CodeLabel end = code.newLabel();
            CodeLabel[] labels = new CodeLabel[holes.size()];
            for (int i = 0; i < labels.length; i++) {
                labels[i] = code.newLabel();
            }
            code.loadInt(INDEX);
            code.tableSwitch(0, end, labels);
            for (int i = 0; i < labels.length; i++) {
                FieldPlan field = holes.get(i);
                code.bind(labels[i]);
                loadTyped(code, TARGET);
                code.loadReference(VALUE);
                code.checkCast(Descriptors.castType(field.field.getType()));
                code.putField(owner, field.field.getName(), field.descriptor);
                code.returnVoid();
            }
            code.bind(end);
        }
        code.returnVoid();
    }

    private static String setterSuffix(Class<?> valueType) {
        String name = valueType == Object.class ? "Object" : valueType.getName();
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

}
