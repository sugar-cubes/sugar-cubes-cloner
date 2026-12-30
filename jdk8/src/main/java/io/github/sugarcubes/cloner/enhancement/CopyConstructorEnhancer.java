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

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import io.github.sugarcubes.cloner.bytecode.AccessFlags;
import io.github.sugarcubes.cloner.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.bytecode.ClassStructure;
import io.github.sugarcubes.cloner.bytecode.CodeEmitter;
import io.github.sugarcubes.cloner.bytecode.FieldSpec;
import io.github.sugarcubes.cloner.bytecode.MethodSpec;

/**
 * Adds a copy constructor to a class file, see {@code io.github.sugarcubes.cloner.generation.CopyConstructors} for its
 * contract.
 *
 * <p>The constructor is synthetic, private in final classes and protected in the others: constructors of subclasses
 * call it. A protected constructor would change the serial version computed for a serializable class without
 * {@code serialVersionUID}, so such a class gets {@code serialVersionUID} with the value computed for the original
 * class.</p>
 *
 * @author Maxim Butov
 */
public final class CopyConstructorEnhancer {

    /**
     * Result of enhancing a class file.
     */
    public enum Status {

        /**
         * The copy constructor is added.
         */
        ENHANCED,

        /**
         * The class already has the copy constructor.
         */
        ALREADY_ENHANCED,

        /**
         * The class does not match the masks, is not a class (interface, enum, annotation, descriptor) or is never
         * copied by the cloner (e.g. a Kotlin singleton).
         */
        IGNORED,

        /**
         * The class matches the masks but cannot get a copy constructor, see the problem.
         */
        SKIPPED,

        /**
         * The class file has a version which the bytecode engine does not support yet.
         */
        UNSUPPORTED,

    }

    /**
     * Result of enhancing a class file.
     */
    public static final class Result {

        private final Status status;

        private final byte[] bytes;

        private final String problem;

        Result(Status status, byte[] bytes, String problem) {
            this.status = status;
            this.bytes = bytes;
            this.problem = problem;
        }

        /**
         * Adds the members to the class file.
         */
        static Result added(byte[] bytes, BytecodeBackend backend, List<FieldSpec> fields, MethodSpec constructor) {
            try {
                byte[] enhanced = backend.addMembers(bytes, fields, Collections.singletonList(constructor));
                return new Result(Status.ENHANCED, enhanced, null);
            }
            catch (RuntimeException e) {
                // e.g. no room in the constant pool, every engine throws its own exception
                return failed(bytes, "the copy constructor cannot be added", e);
            }
        }

        /**
         * The engine has failed: the message of an exception of another kind says little without its class.
         */
        static Result failed(byte[] bytes, String problem, RuntimeException e) {
            return new Result(Status.SKIPPED, bytes, String.format("%s: %s", problem,
                e instanceof IllegalArgumentException && e.getMessage() != null ? e.getMessage() : e));
        }

        /**
         * Returns the status.
         *
         * @return status
         */
        public Status getStatus() {
            return status;
        }

        /**
         * Returns the enhanced class file.
         *
         * @return class file, the original one unless enhanced
         */
        public byte[] getBytes() {
            return bytes;
        }

        /**
         * Returns the problem of a skipped class.
         *
         * @return problem or {@code null}
         */
        public String getProblem() {
            return problem;
        }

    }

    private static final String COPY_CONSTRUCTORS = CopyConstructorNames.COPY_CONSTRUCTORS;

    private static final String INIT = "<init>";

    private static final String REGISTER = "register";

    private static final String REGISTER_DESCRIPTOR = "(Lio/github/sugarcubes/cloner/CopyContext;Ljava/lang/Object;)V";

    private static final String COPY = "copy";

    private static final String COPY_DESCRIPTOR = "(Lio/github/sugarcubes/cloner/CopyContext;Ljava/lang/Object;"
        + "Ljava/lang/Object;Ljava/lang/Class;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/Object;";

    private static final String OBJECT_DESCRIPTOR = "Ljava/lang/Object;";

    /**
     * Local variables of the copy constructor.
     */
    private static final int THIS = 0;

    private static final int MARKER = 1;

    private static final int ORIGINAL = 2;

    private static final int CONTEXT = 3;

    /**
     * Class files older than Java 5 cannot load class constants.
     */
    private static final int MIN_VERSION = 49;

    private CopyConstructorEnhancer() {
    }

    /**
     * Adds the copy constructor to the class file if the class matches the masks and can get it.
     *
     * @param bytes class file
     * @param hierarchy classes which are enhanced and their superclasses
     * @param backend bytecode engine
     * @return result
     */
    public static Result enhance(byte[] bytes, ClassHierarchy hierarchy, BytecodeBackend backend) {
        return enhance(bytes, hierarchy, backend, field -> true);
    }

    /**
     * Adds the copy constructor to the class file if the class matches the masks and can get it. A loaded class which
     * is redefined may not get new fields: it gets the static fields which it declares already, a class enhanced by
     * older build tools has fewer of them.
     *
     * @param bytes class file
     * @param hierarchy classes which are enhanced and their superclasses
     * @param backend bytecode engine
     * @param addsField tells whether the static field of the name may be added with the copy constructor
     * @return result
     */
    public static Result enhance(byte[] bytes, ClassHierarchy hierarchy, BytecodeBackend backend,
        Predicate<String> addsField) {
        if (!ClassFiles.isClassFile(bytes)) {
            return new Result(Status.SKIPPED, bytes, "not a class file");
        }
        if (!backend.canRead(bytes)) {
            return new Result(Status.UNSUPPORTED, bytes, String.format("class file version %d is not supported by "
                + "the bytecode engine", ClassFiles.majorVersion(bytes)));
        }
        ClassStructure structure;
        try {
            structure = backend.read(bytes);
        }
        catch (RuntimeException e) {
            // the engines throw anything for a broken class file
            return Result.failed(bytes, "the class file cannot be read", e);
        }
        return enhance(bytes, structure, hierarchy, backend, addsField);
    }

    private static Result enhance(byte[] bytes, ClassStructure structure, ClassHierarchy hierarchy,
        BytecodeBackend backend, Predicate<String> addsField) {
        ClassInfo info = ClassInfo.of(structure);
        String name = info.getName();
        if (isIgnored(info, hierarchy)) {
            return new Result(Status.IGNORED, bytes, null);
        }
        if (info.hasCopyConstructor()) {
            return new Result(Status.ALREADY_ENHANCED, bytes, null);
        }
        Optional<String> problem = hierarchy.problem(name);
        if (problem.isPresent()) {
            return new Result(Status.SKIPPED, bytes, problem.get());
        }
        if (structure.getMajorVersion() < MIN_VERSION) {
            return new Result(Status.SKIPPED, bytes, "class file older than Java 5");
        }
        MethodSpec constructor = constructor(structure);
        if (!constructor.fitsClassFile()) {
            return new Result(Status.SKIPPED, bytes, String.format("too many fields: the copy constructor would exceed "
                + "%d bytes of code", MethodSpec.MAX_CODE_LENGTH));
        }
        List<FieldSpec> fields = new ArrayList<>();
        if (hierarchy.copyConstructorChangesSerialVersion(info) && addsField.test(ClassInfo.SERIAL_VERSION_UID)) {
            // computed before the members are added
            fields.add(new FieldSpec(AccessFlags.STATIC | AccessFlags.FINAL, ClassInfo.SERIAL_VERSION_UID, "J",
                SerialVersionUid.compute(structure)));
        }
        if (addsField.test(CopyConstructorNames.FIELD_COUNT)) {
            // private static, so not a part of the computed serial version
            fields.add(new FieldSpec(AccessFlags.PRIVATE | AccessFlags.STATIC | AccessFlags.FINAL
                | AccessFlags.SYNTHETIC, CopyConstructorNames.FIELD_COUNT, "I", instanceFields(structure).size()));
        }
        return Result.added(bytes, backend, fields, constructor);
    }

    /**
     * Returns the internal name of the class of the cloner whose methods the copy constructors call, see
     * {@link #isCalledClass(ClassStructure)}.
     *
     * @return internal name
     */
    public static String calledClass() {
        return COPY_CONSTRUCTORS;
    }

    /**
     * Tells whether the class is the one of {@link #calledClass()} of a cloner which the copy constructors written by
     * this enhancer can call: an older cloner lacks methods, and a class enhanced for a newer one fails to link when
     * it is cloned.
     *
     * @param copyConstructors structure of the class of a cloner
     * @return {@code true} if it has the methods which the copy constructors call
     */
    public static boolean isCalledClass(ClassStructure copyConstructors) {
        return hasMethod(copyConstructors, REGISTER, REGISTER_DESCRIPTOR)
            && hasMethod(copyConstructors, COPY, COPY_DESCRIPTOR);
    }

    private static boolean hasMethod(ClassStructure structure, String name, String descriptor) {
        for (ClassStructure.Member method : structure.getMethods()) {
            if (name.equals(method.getName()) && descriptor.equals(method.getDescriptor())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Tells whether a loaded class has the copy constructor, e.g. added by the agent when it was loaded.
     *
     * @param type loaded class
     * @return {@code true} if it has
     */
    public static boolean hasCopyConstructor(Class<?> type) {
        // the classes of the parameters by name: this package does not depend on the engine
        String[] expected = {CopyConstructorNames.COPY_CONSTRUCTORS.replace('/', '.'), type.getName(),
            CopyConstructorNames.COPY_CONTEXT.replace('/', '.')};
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            String[] parameters = Arrays.stream(constructor.getParameterTypes()).map(Class::getName)
                .toArray(String[]::new);
            if (Arrays.equals(expected, parameters)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Tells whether the class needs no copy constructor: it does not match the masks, is not a class or is never
     * copied by the cloner.
     */
    private static boolean isIgnored(ClassInfo info, ClassHierarchy hierarchy) {
        String name = info.getName();
        return !hierarchy.isTarget(name) || !ClassHierarchy.isClass(info) || hierarchy.neverCopied(name).isPresent();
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

    /**
     * The copy constructor: calls the copy constructor of the superclass, or the constructor of {@code Object} and
     * registers the clone, then copies the instance fields declared by the class.
     */
    private static MethodSpec constructor(ClassStructure structure) {
        String owner = structure.getName();
        String superName = structure.getSuperName();
        boolean top = ClassHierarchy.OBJECT.equals(superName);
        List<ClassStructure.Member> fields = instanceFields(structure);
        int access = (structure.is(AccessFlags.FINAL) ? AccessFlags.PRIVATE : AccessFlags.PROTECTED)
            | AccessFlags.SYNTHETIC;
        return new MethodSpec(access, INIT, CopyConstructorNames.descriptor(owner), code -> {
            code.loadReference(THIS);
            if (top) {
                code.invokeSpecial(superName, INIT, "()V");
                code.loadReference(CONTEXT);
                code.loadReference(THIS);
                code.invokeStatic(COPY_CONSTRUCTORS, REGISTER, REGISTER_DESCRIPTOR);
            }
            else {
                code.loadReference(MARKER);
                code.loadReference(ORIGINAL);
                code.loadReference(CONTEXT);
                code.invokeSpecial(superName, INIT, CopyConstructorNames.descriptor(superName));
            }
            for (ClassStructure.Member field : fields) {
                copyField(code, owner, field.getName(), field.getDescriptor());
            }
            code.returnVoid();
        });
    }

    /**
     * {@code this.f = original.f} for primitives,
     * {@code this.f = (T) CopyConstructors.copy(context, original.f, this, Owner.class, "f", "LT;")} for references.
     */
    private static void copyField(CodeEmitter code, String owner, String name, String descriptor) {
        code.loadReference(THIS);
        char sort = descriptor.charAt(0);
        if (sort != 'L' && sort != '[') {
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
            code.checkCast(sort == 'L' ? descriptor.substring(1, descriptor.length() - 1) : descriptor);
        }
        code.putField(owner, name, descriptor);
    }

}
