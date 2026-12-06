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

import java.lang.classfile.CodeBuilder;
import java.lang.classfile.Label;
import java.lang.classfile.instruction.SwitchCase;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.util.ArrayList;
import java.util.List;

import io.github.sugarcubes.cloner.bytecode.CodeEmitter;
import io.github.sugarcubes.cloner.bytecode.CodeLabel;

/**
 * Emitter of the instructions of {@link ClassFileBytecodeBackend}, writing to a code builder of the ClassFile API.
 *
 * @param code code builder
 * @author Maxim Butov
 */
record ClassFileEmitter(CodeBuilder code) implements CodeEmitter {

    @Override
    public void loadReference(int slot) {
        code.aload(slot);
    }

    @Override
    public void loadInt(int slot) {
        code.iload(slot);
    }

    @Override
    public void pushNull() {
        code.aconst_null();
    }

    @Override
    public void pushInt(int value) {
        code.loadConstant(value);
    }

    @Override
    public void checkCast(String type) {
        code.checkcast(type(type));
    }

    @Override
    public void getField(String owner, String name, String descriptor) {
        code.getfield(ClassDesc.ofInternalName(owner), name, ClassDesc.ofDescriptor(descriptor));
    }

    @Override
    public void putField(String owner, String name, String descriptor) {
        code.putfield(ClassDesc.ofInternalName(owner), name, ClassDesc.ofDescriptor(descriptor));
    }

    @Override
    public void loadString(String value) {
        code.loadConstant(value);
    }

    @Override
    public void loadClass(String type) {
        code.loadConstant(ClassDesc.ofInternalName(type));
    }

    @Override
    public void getStatic(String owner, String name, String descriptor) {
        code.getstatic(ClassDesc.ofInternalName(owner), name, ClassDesc.ofDescriptor(descriptor));
    }

    @Override
    public void putStatic(String owner, String name, String descriptor) {
        code.putstatic(ClassDesc.ofInternalName(owner), name, ClassDesc.ofDescriptor(descriptor));
    }

    @Override
    public void invokeStatic(String owner, String name, String descriptor) {
        code.invokestatic(ClassDesc.ofInternalName(owner), name, MethodTypeDesc.ofDescriptor(descriptor));
    }

    @Override
    public void invokeSpecial(String owner, String name, String descriptor) {
        code.invokespecial(ClassDesc.ofInternalName(owner), name, MethodTypeDesc.ofDescriptor(descriptor));
    }

    @Override
    public void invokeVirtual(String owner, String name, String descriptor) {
        code.invokevirtual(ClassDesc.ofInternalName(owner), name, MethodTypeDesc.ofDescriptor(descriptor));
    }

    @Override
    public void storeReference(int slot) {
        code.astore(slot);
    }

    @Override
    public void ifNull(CodeLabel label) {
        code.ifnull(((ClassFileLabel) label).label());
    }

    @Override
    public void dup() {
        code.dup();
    }

    @Override
    public void newArray(String componentType) {
        code.anewarray(type(componentType));
    }

    @Override
    public void storeArrayElement() {
        code.aastore();
    }

    @Override
    public void returnVoid() {
        code.return_();
    }

    @Override
    public void returnReference() {
        code.areturn();
    }

    @Override
    public CodeLabel newLabel() {
        return new ClassFileLabel(code.newLabel());
    }

    @Override
    public void bind(CodeLabel label) {
        code.labelBinding(((ClassFileLabel) label).label());
    }

    @Override
    public void tableSwitch(int low, CodeLabel defaultLabel, CodeLabel... labels) {
        List<SwitchCase> cases = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            cases.add(SwitchCase.of(low + i, ((ClassFileLabel) labels[i]).label()));
        }
        code.tableswitch(low, low + labels.length - 1, ((ClassFileLabel) defaultLabel).label(), cases);
    }

    private static ClassDesc type(String type) {
        // arrays are given by descriptors
        return type.startsWith("[") ? ClassDesc.ofDescriptor(type) : ClassDesc.ofInternalName(type);
    }

    /**
     * Label of the ClassFile API.
     *
     * @param label label
     */
    private record ClassFileLabel(Label label) implements CodeLabel {

    }

}
