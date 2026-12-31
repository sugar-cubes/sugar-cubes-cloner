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
package io.github.sugarcubes.cloner.bytecode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;


/**
 * Backend on the ASM library; loading this class needs ASM, so its availability is checked without touching this
 * class. Uses only public members of this package: it may be defined by another class loader, which sees the ASM of
 * the class being changed.
 *
 * @author Maxim Butov
 */
public final class AsmBytecodeBackend implements BytecodeBackend {

    /**
     * Access flags of the class file; ASM adds its own above them, e.g. for deprecated members.
     */
    private static final int CLASS_FILE_FLAGS = 0xFFFF;

    /**
     * The minor version is in the upper half of the version of ASM.
     */
    private static final int MAJOR_VERSION = 0xFFFF;

    @Override
    public byte[] write(int version, String name, String superName, List<FieldSpec> fields, List<MethodSpec> methods) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS) {
            @Override
            protected String getCommonSuperClass(String type1, String type2) {
                // frames of the template never merge different classes, so classes are not loaded to find out
                return "java/lang/Object";
            }
        };
        writer.visit(version, Opcodes.ACC_FINAL | Opcodes.ACC_SUPER | Opcodes.ACC_SYNTHETIC, name, null,
            superName, null);
        for (FieldSpec field : fields) {
            writer.visitField(field.getAccess(), field.getName(), field.getDescriptor(), null, null).visitEnd();
        }
        for (MethodSpec method : methods) {
            MethodVisitor visitor = writer.visitMethod(method.getAccess(), method.getName(), method.getDescriptor(), null,
                null);
            visitor.visitCode();
            method.emit(new Emitter(visitor));
            visitor.visitMaxs(0, 0);
            visitor.visitEnd();
        }
        writer.visitEnd();
        return writer.toByteArray();
    }

    @Override
    public boolean canRead(byte[] bytes) {
        try {
            new ClassReader(bytes);
            return true;
        }
        catch (IllegalArgumentException e) {
            // "Unsupported class file major version 99"; without a message an unknown constant of a broken file
            return e.getMessage() == null;
        }
        catch (IndexOutOfBoundsException e) {
            // a broken file of a version which ASM knows: read() tells
            return true;
        }
    }

    @Override
    public ClassStructure read(byte[] bytes) {
        StructureReader reader = new StructureReader();
        try {
            new ClassReader(bytes).accept(reader,
                ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        catch (IndexOutOfBoundsException e) {
            // how ASM fails on a truncated file
            throw new IllegalArgumentException("the class file ends before its content", e);
        }
        return reader.result();
    }

    @Override
    public byte[] addMembers(byte[] bytes, List<FieldSpec> fields, List<MethodSpec> methods) {
        ClassReader reader = new ClassReader(bytes);
        // the added code does not branch, it needs no frames
        ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public void visitEnd() {
                for (FieldSpec field : fields) {
                    super.visitField(field.getAccess(), field.getName(), field.getDescriptor(), null,
                        field.getConstantValue()).visitEnd();
                }
                for (MethodSpec method : methods) {
                    MethodVisitor visitor = super.visitMethod(method.getAccess(), method.getName(),
                        method.getDescriptor(), null, null);
                    if (method.getAnnotation() != null) {
                        annotate(visitor, method.getAnnotation());
                    }
                    visitor.visitCode();
                    method.emit(new Emitter(visitor));
                    visitor.visitMaxs(0, 0);
                    visitor.visitEnd();
                }
                super.visitEnd();
            }
        }, 0);
        return writer.toByteArray();
    }

    private static void annotate(MethodVisitor method, AnnotationSpec annotation) {
        AnnotationVisitor visitor = method.visitAnnotation(annotation.getDescriptor(), true);
        annotation.getElements().forEach((name, value) -> {
            if (value instanceof List) {
                AnnotationVisitor array = visitor.visitArray(name);
                ((List<?>) value).forEach(element -> array.visit(null, element));
                array.visitEnd();
            }
            else {
                visitor.visit(name, value instanceof String ? Type.getType((String) value) : value);
            }
        });
        visitor.visitEnd();
    }

    /**
     * Collects the structure of a class.
     */
    private static final class StructureReader extends ClassVisitor {

        private int version;
        private int access;
        private String name;
        private String superName;
        private List<String> interfaces;
        private final List<ClassStructure.Member> fields = new ArrayList<>();
        private final List<ClassStructure.Member> methods = new ArrayList<>();
        private final List<ClassStructure.InnerClass> innerClasses = new ArrayList<>();
        private final Map<String, Map<String, Object>> annotations = new HashMap<>();

        StructureReader() {
            super(Opcodes.ASM9);
        }

        @Override
        public void visit(int version, int access, String name, String signature, String superName,
            String[] interfaces) {
            this.version = version & MAJOR_VERSION;
            this.access = access & CLASS_FILE_FLAGS;
            this.name = name;
            this.superName = superName;
            this.interfaces = interfaces != null ? Arrays.asList(interfaces) : new ArrayList<>();
        }

        @Override
        public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
            if (!visible) {
                return null;
            }
            Map<String, Object> elements = new HashMap<>();
            annotations.put(descriptor, elements);
            return new AnnotationVisitor(Opcodes.ASM9) {
                @Override
                public void visit(String element, Object value) {
                    if (value instanceof Number || value instanceof String || value instanceof Boolean
                        || value instanceof Character) {
                        elements.put(element, value);
                    }
                }
            };
        }

        @Override
        public void visitInnerClass(String inner, String outerName, String innerName, int access) {
            innerClasses.add(new ClassStructure.InnerClass(inner, outerName, access & CLASS_FILE_FLAGS));
        }

        @Override
        public FieldVisitor visitField(int access, String field, String descriptor, String signature, Object value) {
            fields.add(new ClassStructure.Member(access & CLASS_FILE_FLAGS, field, descriptor));
            return null;
        }

        @Override
        public MethodVisitor visitMethod(int access, String method, String descriptor, String signature,
            String[] exceptions) {
            methods.add(new ClassStructure.Member(access & CLASS_FILE_FLAGS, method, descriptor));
            return null;
        }

        ClassStructure result() {
            return new ClassStructure(version, access, name, superName, interfaces, fields, methods, innerClasses,
                annotations);
        }

    }

    /**
     * Label of ASM.
     */
    private static final class AsmLabel implements CodeLabel {

        final Label label = new Label();

    }

    /**
     * Emitter writing to an ASM method visitor.
     */
    private static final class Emitter implements CodeEmitter {

        /**
         * The largest constant of the {@code iconst_<n>} instructions.
         */
        private static final int MAX_ICONST = 5;

        private final MethodVisitor visitor;

        Emitter(MethodVisitor visitor) {
            this.visitor = visitor;
        }

        @Override
        public void loadReference(int slot) {
            visitor.visitVarInsn(Opcodes.ALOAD, slot);
        }

        @Override
        public void loadInt(int slot) {
            visitor.visitVarInsn(Opcodes.ILOAD, slot);
        }

        @Override
        public void pushNull() {
            visitor.visitInsn(Opcodes.ACONST_NULL);
        }

        @Override
        public void pushInt(int value) {
            if (value >= -1 && value <= MAX_ICONST) {
                visitor.visitInsn(Opcodes.ICONST_0 + value);
            }
            else if (value >= Byte.MIN_VALUE && value <= Byte.MAX_VALUE) {
                visitor.visitIntInsn(Opcodes.BIPUSH, value);
            }
            else if (value >= Short.MIN_VALUE && value <= Short.MAX_VALUE) {
                visitor.visitIntInsn(Opcodes.SIPUSH, value);
            }
            else {
                visitor.visitLdcInsn(value);
            }
        }

        @Override
        public void checkCast(String type) {
            visitor.visitTypeInsn(Opcodes.CHECKCAST, type);
        }

        @Override
        public void getField(String owner, String name, String descriptor) {
            visitor.visitFieldInsn(Opcodes.GETFIELD, owner, name, descriptor);
        }

        @Override
        public void putField(String owner, String name, String descriptor) {
            visitor.visitFieldInsn(Opcodes.PUTFIELD, owner, name, descriptor);
        }

        @Override
        public void loadString(String value) {
            visitor.visitLdcInsn(value);
        }

        @Override
        public void loadClass(String type) {
            visitor.visitLdcInsn(Type.getObjectType(type));
        }

        @Override
        public void getStatic(String owner, String name, String descriptor) {
            visitor.visitFieldInsn(Opcodes.GETSTATIC, owner, name, descriptor);
        }

        @Override
        public void putStatic(String owner, String name, String descriptor) {
            visitor.visitFieldInsn(Opcodes.PUTSTATIC, owner, name, descriptor);
        }

        @Override
        public void invokeStatic(String owner, String name, String descriptor) {
            visitor.visitMethodInsn(Opcodes.INVOKESTATIC, owner, name, descriptor, false);
        }

        @Override
        public void invokeSpecial(String owner, String name, String descriptor) {
            visitor.visitMethodInsn(Opcodes.INVOKESPECIAL, owner, name, descriptor, false);
        }

        @Override
        public void invokeVirtual(String owner, String name, String descriptor) {
            visitor.visitMethodInsn(Opcodes.INVOKEVIRTUAL, owner, name, descriptor, false);
        }

        @Override
        public void storeReference(int slot) {
            visitor.visitVarInsn(Opcodes.ASTORE, slot);
        }

        @Override
        public void ifNull(CodeLabel label) {
            visitor.visitJumpInsn(Opcodes.IFNULL, ((AsmLabel) label).label);
        }

        @Override
        public void dup() {
            visitor.visitInsn(Opcodes.DUP);
        }

        @Override
        public void newArray(String componentType) {
            visitor.visitTypeInsn(Opcodes.ANEWARRAY, componentType);
        }

        @Override
        public void storeArrayElement() {
            visitor.visitInsn(Opcodes.AASTORE);
        }

        @Override
        public void returnVoid() {
            visitor.visitInsn(Opcodes.RETURN);
        }

        @Override
        public void returnReference() {
            visitor.visitInsn(Opcodes.ARETURN);
        }

        @Override
        public CodeLabel newLabel() {
            return new AsmLabel();
        }

        @Override
        public void bind(CodeLabel label) {
            visitor.visitLabel(((AsmLabel) label).label);
        }

        @Override
        public void tableSwitch(int low, CodeLabel defaultLabel, CodeLabel... labels) {
            Label[] targets = new Label[labels.length];
            for (int i = 0; i < labels.length; i++) {
                targets[i] = ((AsmLabel) labels[i]).label;
            }
            visitor.visitTableSwitchInsn(low, low + labels.length - 1, ((AsmLabel) defaultLabel).label, targets);
        }

    }

}
