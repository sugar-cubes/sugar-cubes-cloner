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
import java.util.stream.Collectors;

import io.github.sugarcubes.cloner.bytecode.AccessFlags;
import io.github.sugarcubes.cloner.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.bytecode.ClassStructure;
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

        private final String marker;

        Result(Status status, byte[] bytes, String problem) {
            this(status, bytes, problem, null);
        }

        private Result(Status status, byte[] bytes, String problem, String marker) {
            this.status = status;
            this.bytes = bytes;
            this.problem = problem;
            this.marker = marker;
        }

        /**
         * The class has the copy constructor already.
         */
        static Result alreadyEnhanced(byte[] bytes, String marker) {
            return new Result(Status.ALREADY_ENHANCED, bytes, null, marker);
        }

        /**
         * Adds the members to the class file.
         */
        static Result added(byte[] bytes, BytecodeBackend backend, List<FieldSpec> fields, MethodSpec constructor,
            String marker) {
            try {
                byte[] enhanced = backend.addMembers(bytes, fields, Collections.singletonList(constructor));
                return new Result(Status.ENHANCED, enhanced, null, marker);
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

        /**
         * Returns the class which must be in the package of the enhanced class: the marker of its copy constructor, see
         * {@link CopyConstructorEnhancer#markerClassFile(String)}.
         *
         * @return internal name of the marker, empty if the class has no copy constructor or the marker is a class of
         *     the cloner
         */
        public Optional<String> getMarker() {
            return Optional.ofNullable(marker).filter(name -> !CopyConstructorNames.isOld(name)
                && !CopyConstructorNames.CLONER_MARKER.equals(name));
        }

    }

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
     * is redefined may not get new fields: it gets {@code serialVersionUID} only if it declares it already.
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
            return Result.alreadyEnhanced(bytes, info.getCopyConstructorMarker());
        }
        Optional<String> problem = hierarchy.problem(name);
        if (problem.isPresent()) {
            return new Result(Status.SKIPPED, bytes, problem.get());
        }
        if (structure.getMajorVersion() < MIN_VERSION) {
            return new Result(Status.SKIPPED, bytes, "class file older than Java 5");
        }
        String marker = hierarchy.newMarker(name);
        MethodSpec constructor = CopyConstructorCode.of(structure, marker,
            SuperConstructors.marker(hierarchy, structure.getSuperName()));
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
        return Result.added(bytes, backend, fields, constructor, marker);
    }

    /**
     * Returns the class file of the marker of copy constructors, always the same for one name.
     *
     * @param marker internal name of the marker, see {@link Result#getMarker()}
     * @return class file
     */
    public static byte[] markerClassFile(String marker) {
        return MarkerClassFile.of(marker);
    }

    /**
     * Returns the marker of the cloner, for a class loaded with the cloner whose package cannot get a marker.
     *
     * @return internal name
     */
    public static String clonerMarker() {
        return CopyConstructorNames.CLONER_MARKER;
    }

    /**
     * Returns the internal name of the class of the cloner whose methods the copy constructors call, see
     * {@link #isCalledClass(ClassStructure)}.
     *
     * @return internal name
     */
    public static String calledClass() {
        return CopyConstructorNames.COPY_CONSTRUCTORS;
    }

    /**
     * Tells whether the class is the one of {@link #calledClass()} of a cloner which the copy constructors written by
     * this enhancer can call: an older cloner lacks methods, and it does not find the constructors.
     *
     * @param copyConstructors structure of the class of a cloner
     * @return {@code true} if it has the methods which the copy constructors call
     */
    public static boolean isCalledClass(ClassStructure copyConstructors) {
        return hasMethod(copyConstructors, CopyConstructorCode.REGISTER, CopyConstructorCode.REGISTER_DESCRIPTOR)
            && hasMethod(copyConstructors, CopyConstructorCode.COPY, CopyConstructorCode.COPY_DESCRIPTOR);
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
     * Finds the copy constructor of a loaded class, e.g. added by the agent when it was loaded.
     *
     * @param type loaded class
     * @return internal name of the marker of the copy constructor, empty if the class has none
     */
    public static Optional<String> markerOf(Class<?> type) {
        String name = internalName(type);
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            // the classes of the parameters by name: this package does not depend on the engine
            String descriptor = Arrays.stream(constructor.getParameterTypes())
                .map(parameter -> String.format("L%s;", internalName(parameter)))
                .collect(Collectors.joining("", "(", ")V"));
            String marker = CopyConstructorNames.markerOf(name, descriptor);
            if (marker != null) {
                return Optional.of(marker);
            }
        }
        return Optional.empty();
    }

    private static String internalName(Class<?> type) {
        return type.getName().replace('.', '/');
    }

    /**
     * Tells whether the class needs no copy constructor: it does not match the masks, is not a class or is never
     * copied by the cloner.
     */
    private static boolean isIgnored(ClassInfo info, ClassHierarchy hierarchy) {
        String name = info.getName();
        return !hierarchy.isTarget(name) || !ClassHierarchy.isClass(info) || hierarchy.neverCopied(name).isPresent();
    }

}
