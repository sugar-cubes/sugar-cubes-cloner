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
package io.github.sugarcubes.cloner.tools;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Opcodes;

/**
 * What a class file tells about Kotlin and Scala: the kind of the class from {@code kotlin.Metadata}, the static final
 * fields holding instances of classes, among them the instance of a Kotlin {@code object} ({@code INSTANCE}) or of a
 * Scala {@code object} ({@code MODULE$}), and the enclosing class. The same facts by which the cloner recognizes
 * singletons at runtime ({@code io.github.sugarcubes.cloner.engine.LanguageTypes}), read from bytecode.
 *
 * @author Maxim Butov
 */
public final class LanguageInfo {

    /**
     * Neither a Kotlin class nor a Scala object.
     */
    public static final LanguageInfo NONE = new LanguageInfo(0, Collections.emptySet(), null, false, false);

    /**
     * Kind of {@code kotlin.Metadata} for classes, the default value of {@code k}.
     */
    public static final int CLASS_KIND = 1;

    private static final String METADATA = "Lkotlin/Metadata;";

    private static final String INSTANCE = "INSTANCE";

    private static final String MODULE = "MODULE$";

    /**
     * Kind of {@code kotlin.Metadata}, {@code 0} for other classes.
     */
    private final int kind;

    /**
     * Internal names of the types of the static final fields.
     */
    private final Set<String> constants;

    private final String outer;

    private final boolean holdsItself;

    private final boolean scalaObject;

    private LanguageInfo(int kind, Set<String> constants, String outer, boolean holdsItself, boolean scalaObject) {
        this.kind = kind;
        this.constants = Collections.unmodifiableSet(constants);
        this.outer = outer;
        this.holdsItself = holdsItself;
        this.scalaObject = scalaObject;
    }

    /**
     * Tells whether the class file carries {@code kotlin.Metadata}.
     *
     * @return {@code true} for Kotlin classes
     */
    public boolean isKotlin() {
        return kind != 0;
    }

    /**
     * Returns the kind of {@code kotlin.Metadata}: {@code 1} for classes, including objects, other values for file
     * facades and synthetic classes, which have no instances.
     *
     * @return kind, {@code 0} for other classes
     */
    public int getKind() {
        return kind;
    }

    /**
     * Tells whether the class holds its instance in {@code public static final INSTANCE}: a Kotlin {@code object}, if
     * the class is a Kotlin one.
     *
     * @return {@code true} for an object
     */
    public boolean holdsItself() {
        return holdsItself;
    }

    /**
     * Tells whether the class holds its instance in {@code static final MODULE$}: a Scala {@code object}.
     *
     * @return {@code true} for a Scala object
     */
    public boolean isScalaObject() {
        return scalaObject;
    }

    /**
     * Tells whether the class has a static final field of the type: the type is its companion object.
     *
     * @param type internal name of the type
     * @return {@code true} if the class holds a constant of the type
     */
    public boolean holdsConstantOf(String type) {
        return constants.contains(type);
    }

    /**
     * Returns the enclosing class.
     *
     * @return internal name or {@code null} for a top level class
     */
    public String getOuter() {
        return outer;
    }

    /**
     * Collects the information while a class file is visited, passes the visit on.
     */
    static final class Reader extends ClassVisitor {

        private final String name;

        private int kind;

        private final Set<String> constants = new HashSet<>();

        private boolean holdsItself;

        private boolean scalaObject;

        private String outer;

        Reader(String name, ClassVisitor next) {
            super(Opcodes.ASM9, next);
            this.name = name;
        }

        @Override
        public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
            if (!METADATA.equals(descriptor)) {
                return super.visitAnnotation(descriptor, visible);
            }
            kind = CLASS_KIND;
            return new AnnotationVisitor(Opcodes.ASM9) {
                @Override
                public void visit(String attribute, Object value) {
                    if ("k".equals(attribute) && value instanceof Integer) {
                        kind = (Integer) value;
                    }
                }
            };
        }

        @Override
        public void visitInnerClass(String inner, String outerName, String innerName, int access) {
            if (name.equals(inner)) {
                outer = outerName;
            }
            super.visitInnerClass(inner, outerName, innerName, access);
        }

        @Override
        public FieldVisitor visitField(int access, String field, String descriptor, String signature, Object value) {
            int constant = Opcodes.ACC_STATIC | Opcodes.ACC_FINAL;
            if ((access & constant) == constant && descriptor.startsWith("L")) {
                String type = descriptor.substring(1, descriptor.length() - 1);
                constants.add(type);
                holdsItself |= INSTANCE.equals(field) && name.equals(type);
                scalaObject |= MODULE.equals(field) && name.equals(type);
            }
            return super.visitField(access, field, descriptor, signature, value);
        }

        LanguageInfo result() {
            return kind == 0 && !scalaObject ? NONE : new LanguageInfo(kind, constants, outer, holdsItself, scalaObject);
        }

    }

}
