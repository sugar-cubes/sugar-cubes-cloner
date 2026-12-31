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
package io.github.sugarcubes.cloner.enhancement;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import io.github.sugarcubes.cloner.bytecode.AccessFlags;
import io.github.sugarcubes.cloner.bytecode.AnnotationSpec;
import io.github.sugarcubes.cloner.bytecode.ClassStructure;
import io.github.sugarcubes.cloner.bytecode.CodeEmitter;
import io.github.sugarcubes.cloner.bytecode.MethodSpec;

/**
 * Writes the code of a copy constructor and the annotation which describes it.
 *
 * @author Maxim Butov
 */
final class CopyConstructorCode {

    static final String REGISTER = "register";

    static final String REGISTER_DESCRIPTOR = "(Lio/github/sugarcubes/cloner/CopyContext;Ljava/lang/Object;)V";

    static final String COPY = "copy";

    static final String COPY_DESCRIPTOR = "(Lio/github/sugarcubes/cloner/CopyContext;Ljava/lang/Object;"
        + "Ljava/lang/Object;Ljava/lang/Class;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;";

    private static final String COPY_CONSTRUCTORS = CopyConstructorNames.COPY_CONSTRUCTORS;

    private static final String INIT = "<init>";

    private static final String OBJECT_DESCRIPTOR = "Ljava/lang/Object;";

    private static final String VOID_DESCRIPTOR = "V";

    /**
     * Local variables of the copy constructor.
     */
    private static final int THIS = 0;

    private static final int ORIGINAL = 2;

    private static final int CONTEXT = 3;

    private CopyConstructorCode() {
    }

    /**
     * The copy constructor: calls the copy constructor of the superclass, or the constructor of {@code Object} and
     * registers the clone, then copies the instance fields declared by the class.
     *
     * @param structure class
     * @param marker internal name of the marker of the constructor
     * @param superMarker internal name of the marker of the copy constructor of the superclass, {@code null} if the
     *     superclass is {@code Object}
     */
    static MethodSpec of(ClassStructure structure, String marker, String superMarker) {
        String owner = structure.getName();
        String superName = structure.getSuperName();
        List<ClassStructure.Member> fields = instanceFields(structure);
        int access = (structure.is(AccessFlags.FINAL) ? AccessFlags.PRIVATE : AccessFlags.PROTECTED)
            | AccessFlags.SYNTHETIC;
        return new MethodSpec(access, INIT, CopyConstructorNames.descriptor(marker, owner), code -> {
            if (superMarker == null || fields.stream().anyMatch(CopyConstructorCode::isReference)) {
                code.loadReference(CONTEXT);
                code.checkCast(CopyConstructorNames.COPY_CONTEXT);
                code.storeReference(CONTEXT);
            }
            code.loadReference(THIS);
            if (superMarker == null) {
                code.invokeSpecial(superName, INIT, "()V");
                code.loadReference(CONTEXT);
                code.loadReference(THIS);
                code.invokeStatic(COPY_CONSTRUCTORS, REGISTER, REGISTER_DESCRIPTOR);
            }
            else {
                // a marker has no instances
                code.pushNull();
                code.loadReference(ORIGINAL);
                code.loadReference(CONTEXT);
                code.invokeSpecial(superName, INIT, CopyConstructorNames.descriptor(superMarker, superName));
            }
            for (ClassStructure.Member field : fields) {
                copyField(code, owner, field.getName(), field.getDescriptor());
            }
            code.returnVoid();
        }, CopyConstructorNames.isOld(marker) ? null : annotation(marker, superMarker, fields));
    }

    /**
     * Tells the cloner of the application, which may be another version, what the copy constructor does.
     */
    private static AnnotationSpec annotation(String marker, String superMarker, List<ClassStructure.Member> fields) {
        return new AnnotationSpec(classDescriptor(marker))
            .with(CopyConstructorNames.CONTRACT_ELEMENT, CopyConstructorNames.CONTRACT)
            .withClass(CopyConstructorNames.CLONER_ELEMENT, classDescriptor(COPY_CONSTRUCTORS))
            .withClass(CopyConstructorNames.SUPER_MARKER_ELEMENT,
                superMarker == null ? VOID_DESCRIPTOR : classDescriptor(superMarker))
            .with(CopyConstructorNames.FIELDS_ELEMENT,
                fields.stream().map(ClassStructure.Member::getName).collect(Collectors.toList()));
    }

    private static String classDescriptor(String internalName) {
        return String.format("L%s;", internalName);
    }

    /**
     * {@code this.f = original.f} for primitives,
     * {@code this.f = (T) CopyConstructors.copy(context, original.f, this, Owner.class, "f", "LT;")} for references.
     */
    private static void copyField(CodeEmitter code, String owner, String name, String descriptor) {
        code.loadReference(THIS);
        if (!isReference(descriptor)) {
            code.loadReference(ORIGINAL);
            code.getField(owner, name, descriptor);
            code.putField(owner, name, descriptor);
            return;
        }
        code.loadReference(CONTEXT);
        code.loadReference(ORIGINAL);
        code.getField(owner, name, descriptor);
        code.loadReference(THIS);
        code.loadClass(owner);
        code.loadString(name);
        code.loadString(descriptor);
        code.invokeStatic(COPY_CONSTRUCTORS, COPY, COPY_DESCRIPTOR);
        if (!OBJECT_DESCRIPTOR.equals(descriptor)) {
            // an internal name for classes, the descriptor for arrays
            code.checkCast(descriptor.charAt(0) == 'L' ? descriptor.substring(1, descriptor.length() - 1) : descriptor);
        }
        code.putField(owner, name, descriptor);
    }

    private static boolean isReference(ClassStructure.Member field) {
        return isReference(field.getDescriptor());
    }

    private static boolean isReference(String descriptor) {
        return descriptor.charAt(0) == 'L' || descriptor.charAt(0) == '[';
    }

    /**
     * The instance fields declared by the class, which the copy constructor copies.
     */
    private static List<ClassStructure.Member> instanceFields(ClassStructure structure) {
        List<ClassStructure.Member> fields = new ArrayList<>();
        for (ClassStructure.Member field : structure.getFields()) {
            if (!field.is(AccessFlags.STATIC)) {
                fields.add(field);
            }
        }
        return fields;
    }

}
