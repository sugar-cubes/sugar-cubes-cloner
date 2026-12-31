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
import java.lang.classfile.Attributes;
import java.lang.classfile.ClassModel;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.attribute.InnerClassInfo;
import java.lang.classfile.attribute.RuntimeVisibleAnnotationsAttribute;
import java.lang.classfile.constantpool.ClassEntry;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.github.sugarcubes.cloner.bytecode.ClassStructure;

/**
 * Reads the structure of a class from the model of the ClassFile API.
 *
 * @author Maxim Butov
 */
final class ClassFileStructure {

    private ClassFileStructure() {
    }

    static ClassStructure of(ClassModel model) {
        List<ClassStructure.Member> fields = model.fields().stream().map(ClassFileStructure::member).toList();
        List<ClassStructure.Member> methods = model.methods().stream().map(ClassFileStructure::member).toList();
        List<ClassStructure.InnerClass> innerClasses = model.findAttribute(Attributes.innerClasses())
            .map(attribute -> attribute.classes().stream().map(ClassFileStructure::innerClass).toList())
            .orElse(List.of());
        Map<String, Map<String, Object>> annotations = new HashMap<>();
        for (Annotation annotation : model.findAttribute(Attributes.runtimeVisibleAnnotations())
            .map(RuntimeVisibleAnnotationsAttribute::annotations).orElse(List.of())) {
            annotations.put(annotation.className().stringValue(), elements(annotation));
        }
        return new ClassStructure(model.majorVersion(), model.flags().flagsMask(), model.thisClass().asInternalName(),
            model.superclass().map(ClassEntry::asInternalName).orElse(null),
            model.interfaces().stream().map(ClassEntry::asInternalName).toList(), fields, methods, innerClasses,
            annotations);
    }

    private static ClassStructure.Member member(FieldModel field) {
        return new ClassStructure.Member(field.flags().flagsMask(), field.fieldName().stringValue(),
            field.fieldType().stringValue());
    }

    private static ClassStructure.Member member(MethodModel method) {
        return new ClassStructure.Member(method.flags().flagsMask(), method.methodName().stringValue(),
            method.methodType().stringValue());
    }

    private static ClassStructure.InnerClass innerClass(InnerClassInfo inner) {
        return new ClassStructure.InnerClass(inner.innerClass().asInternalName(),
            inner.outerClass().map(ClassEntry::asInternalName).orElse(null), inner.flagsMask());
    }

    /**
     * Returns the elements of constant values: primitives and strings.
     */
    private static Map<String, Object> elements(Annotation annotation) {
        Map<String, Object> elements = new HashMap<>();
        for (AnnotationElement element : annotation.elements()) {
            if (element.value() instanceof AnnotationValue.OfConstant constant) {
                elements.put(element.name().stringValue(), constant.resolvedValue());
            }
        }
        return elements;
    }

}
