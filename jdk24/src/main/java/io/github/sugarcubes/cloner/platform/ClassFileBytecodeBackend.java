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

import java.lang.classfile.Annotation;
import java.lang.classfile.AnnotationElement;
import java.lang.classfile.AnnotationValue;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassHierarchyResolver;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.attribute.ConstantValueAttribute;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.util.ArrayList;
import java.util.List;

import io.github.sugarcubes.cloner.bytecode.AnnotationSpec;
import io.github.sugarcubes.cloner.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.bytecode.ClassStructure;
import io.github.sugarcubes.cloner.bytecode.FieldSpec;
import io.github.sugarcubes.cloner.bytecode.MethodSpec;

/**
 * Backend on the ClassFile API of JDK 24+, with the emitter of the instructions {@link ClassFileEmitter}. Dependent
 * only on the JDK and the package {@code bytecode}: on JDK 24+ the build tools load the classes
 * {@code platform.ClassFile*} from the cloner on the classpath of a compilation and create the backend by reflection.
 * Not public: a public class of a version of the multi-release jar needs one in the base.
 *
 * @author Maxim Butov
 */
final class ClassFileBytecodeBackend implements BytecodeBackend {

    private static final int MAJOR_VERSION_OFFSET = 6;

    private static final int BYTE = 0xFF;

    /**
     * Stack maps of the template never merge different classes, so unknown classes need not be loaded: they are
     * taken for direct subclasses of {@link Object}.
     */
    private static final ClassFile CLASS_FILE = ClassFile.of(ClassFile.ClassHierarchyResolverOption.of(
        ClassHierarchyResolver.defaultResolver().orElse(ClassFileBytecodeBackend::objectSubclass)));

    private static ClassHierarchyResolver.ClassHierarchyInfo objectSubclass(@SuppressWarnings("unused") ClassDesc type) {
        return ClassHierarchyResolver.ClassHierarchyInfo.ofClass(ConstantDescs.CD_Object);
    }

    @Override
    public byte[] write(int version, String name, String superName, List<FieldSpec> fields, List<MethodSpec> methods) {
        return CLASS_FILE.build(ClassDesc.ofInternalName(name), builder -> {
            builder.withVersion(version, 0);
            builder.withFlags(ClassFile.ACC_FINAL | ClassFile.ACC_SUPER | ClassFile.ACC_SYNTHETIC);
            builder.withSuperclass(ClassDesc.ofInternalName(superName));
            for (FieldSpec field : fields) {
                builder.withField(field.getName(), ClassDesc.ofDescriptor(field.getDescriptor()), field.getAccess());
            }
            for (MethodSpec method : methods) {
                builder.withMethodBody(method.getName(), MethodTypeDesc.ofDescriptor(method.getDescriptor()),
                    method.getAccess(), code -> method.emit(new ClassFileEmitter(code)));
            }
        });
    }

    @Override
    public boolean canRead(byte[] bytes) {
        return bytes.length > MAJOR_VERSION_OFFSET + 1
            && ((bytes[MAJOR_VERSION_OFFSET] & BYTE) << Byte.SIZE | (bytes[MAJOR_VERSION_OFFSET + 1] & BYTE))
                <= ClassFile.latestMajorVersion();
    }

    @Override
    public ClassStructure read(byte[] bytes) {
        return ClassFileStructure.of(CLASS_FILE.parse(bytes));
    }

    @Override
    public byte[] addMembers(byte[] bytes, List<FieldSpec> fields, List<MethodSpec> methods) {
        // existing methods are copied as they are; the added code does not branch, it needs no frames
        return CLASS_FILE.transformClass(CLASS_FILE.parse(bytes), ClassTransform.endHandler(builder -> {
            for (FieldSpec field : fields) {
                builder.withField(field.getName(), ClassDesc.ofDescriptor(field.getDescriptor()), fieldBuilder -> {
                    fieldBuilder.withFlags(field.getAccess());
                    if (field.getConstantValue() != null) {
                        fieldBuilder.with(ConstantValueAttribute.of((ConstantDesc) field.getConstantValue()));
                    }
                });
            }
            for (MethodSpec method : methods) {
                builder.withMethod(method.getName(), MethodTypeDesc.ofDescriptor(method.getDescriptor()),
                    method.getAccess(), methodBuilder -> {
                        if (method.getAnnotation() != null) {
                            methodBuilder.with(RuntimeVisibleAnnotationsAttribute.of(annotation(method.getAnnotation())));
                        }
                        methodBuilder.withCode(code -> method.emit(new ClassFileEmitter(code)));
                    });
            }
        }));
    }

    private static Annotation annotation(AnnotationSpec annotation) {
        List<AnnotationElement> elements = new ArrayList<>();
        annotation.getElements().forEach((name, value) -> elements.add(AnnotationElement.of(name, value(value))));
        return Annotation.of(ClassDesc.ofDescriptor(annotation.getDescriptor()), elements);
    }

    private static AnnotationValue value(Object value) {
        if (value instanceof List<?> list) {
            return AnnotationValue.of(list.toArray());
        }
        return value instanceof String descriptor ? AnnotationValue.ofClass(ClassDesc.ofDescriptor(descriptor))
            : AnnotationValue.of(value);
    }

}
