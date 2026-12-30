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

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import io.github.sugarcubes.cloner.bytecode.AccessFlags;
import io.github.sugarcubes.cloner.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.enhancement.ClassInfo.SerialVersion;

/**
 * Classes as the build tools or the cloner agent see them: which classes get copy constructors in this enhancement (the
 * classes of a build, or the classes which a class loader loads) and which superclasses have them.
 *
 * <p>A class gets a copy constructor if it is enhanced, matches the masks, is a class (not an interface,
 * an enum, an annotation, a record, a module or package descriptor), and its superclass is {@code Object} or a class
 * with a copy constructor: the constructor calls the copy constructor of the superclass. A record gets none: the
 * cloner creates it by its canonical constructor, whose checks run for the clone, and a copy constructor could not
 * leave a field to be written later, as it does in a reference cycle.</p>
 *
 * @author Maxim Butov
 */
public abstract class ClassHierarchy {

    /**
     * Internal name of {@code java.lang.Object}.
     */
    public static final String OBJECT = "java/lang/Object";

    /**
     * Internal name of {@code java.lang.Record}.
     */
    public static final String RECORD = "java/lang/Record";

    private static final String SERIALIZABLE = "java/io/Serializable";

    private static final int NOT_A_CLASS = AccessFlags.INTERFACE | AccessFlags.ENUM | AccessFlags.ANNOTATION
        | AccessFlags.MODULE;

    private final ClassMasks targets;

    private final Map<String, Optional<String>> problems = new HashMap<>();

    private final NeverCopiedClasses neverCopied = new NeverCopiedClasses(this);

    /**
     * Constructor.
     *
     * @param targets classes which get copy constructors
     */
    protected ClassHierarchy(ClassMasks targets) {
        this.targets = targets;
    }

    /**
     * Finds the class.
     *
     * @param name internal name
     * @return class information or {@code null} if the class is not found
     */
    protected abstract ClassInfo find(String name);

    /**
     * Reads the class file of a class of the hierarchy. A class of an unsupported version or a broken class file
     * counts as not found: the subclasses get no copy constructors, the others do.
     *
     * @param bytes class file
     * @param backend engine which reads it
     * @return class information or {@code null} if the class file cannot be read
     */
    protected static ClassInfo read(byte[] bytes, BytecodeBackend backend) {
        try {
            return backend.canRead(bytes) ? ClassInfo.read(bytes, backend) : null;
        }
        catch (RuntimeException e) {
            // the engines throw anything for a broken class file
            return null;
        }
    }

    /**
     * Tells whether the class is enhanced: compiled in this build, or loaded after the agent started.
     *
     * @param name internal name
     * @return {@code true} for enhanced classes
     */
    protected abstract boolean isLocal(String name);

    /**
     * Tells whether the class matches the masks.
     *
     * @param name internal name
     * @return {@code true} if it matches
     */
    public boolean isTarget(String name) {
        return targets.matches(name.replace('/', '.'));
    }

    /**
     * Tells why the cloner never copies instances of the class, so it needs no copy constructor: singletons of Kotlin
     * ({@code object}, {@code data object}, {@code companion object}, lambda classes capturing nothing) and Scala
     * ({@code object}, {@code case object}, cases of Scala 3 enums), meta classes of Groovy, which the cloner shares;
     * Kotlin file facades and synthetic classes, which have no instances; jobs of Kotlin coroutines and futures of
     * Scala, which the cloner does not copy.
     *
     * @param name internal name
     * @return the reason or empty if instances of the class may be copied
     */
    public Optional<String> neverCopied(String name) {
        return neverCopied.reason(name);
    }

    /**
     * Tells whether the class implements the interface, as far as the hierarchy is known.
     *
     * @param name internal name of the class
     * @param interfaceName internal name of the interface
     * @return {@code false} if it does not or a supertype is not found
     */
    boolean implementsInterface(String name, String interfaceName) {
        return Boolean.TRUE.equals(implementsInterface(name, interfaceName, new HashSet<>()));
    }

    /**
     * Tells whether the class is a class which is not a record, the only kind which gets copy constructors.
     *
     * @param info class
     * @return {@code false} for interfaces, enums, annotations, records, module and package descriptors
     */
    public static boolean isClass(ClassInfo info) {
        return !info.is(NOT_A_CLASS) && !RECORD.equals(info.getSuperName())
            && !info.getName().endsWith("/package-info");
    }

    /**
     * Explains why an enhanced class which matches the masks and is a class cannot get a copy constructor.
     *
     * @param name internal name
     * @return problem or empty if the class gets a copy constructor, is not a target or not a class
     */
    public Optional<String> targetProblem(String name) {
        ClassInfo info = find(name);
        if (info == null || !isTarget(name) || !isClass(info) || info.hasCopyConstructor()
            || neverCopied(name).isPresent()) {
            return Optional.empty();
        }
        return problem(name);
    }

    /**
     * Explains why an enhanced class which matches the masks cannot get a copy constructor.
     *
     * @param name internal name
     * @return problem or empty if the class gets a copy constructor
     */
    public Optional<String> problem(String name) {
        Optional<String> known = problems.get(name);
        if (known == null) {
            // a cycle is impossible: superclasses form a tree
            known = findProblem(name);
            problems.put(name, known);
        }
        return known;
    }

    private Optional<String> findProblem(String name) {
        ClassInfo info = find(name);
        if (info == null) {
            return Optional.of("not found");
        }
        if (!isClass(info)) {
            return Optional.of("not a class");
        }
        String superName = info.getSuperName();
        if (superName != null && !OBJECT.equals(superName) && !hasCopyConstructor(superName)) {
            if (find(superName) == null) {
                return Optional.of(String.format("superclass %s is not found or its class file cannot be read",
                    superName.replace('/', '.')));
            }
            return Optional.of(String.format("superclass %s has no copy constructor; list it in %s or exclude this "
                + "class", superName.replace('/', '.'), ClassMasks.RESOURCE));
        }
        if (info.getSerialVersion() == SerialVersion.IGNORED_FIELD && copyConstructorChangesSerialVersion(info)) {
            return Optional.of(String.format("serialization ignores the field %s, which is not static final long; "
                + "fix it or exclude this class", ClassInfo.SERIAL_VERSION_UID));
        }
        return Optional.empty();
    }

    /**
     * Tells whether the copy constructor changes the serial version of the class: it is protected in a class which is
     * not final, and the serial version of a serializable class without {@code static final long serialVersionUID} is
     * computed from its members. The enhancement keeps the serial version by the field with the computed value.
     *
     * @param info class
     * @return {@code true} if the serial version changes
     */
    boolean copyConstructorChangesSerialVersion(ClassInfo info) {
        return !info.is(AccessFlags.FINAL) && info.getSerialVersion() != SerialVersion.DECLARED
            && !Boolean.FALSE.equals(isSerializable(info.getName()));
    }

    /**
     * Tells whether the class has a copy constructor or gets it in this enhancement. An enhanced class may have it
     * already without matching the masks, e.g. a class of a library loaded with the agent.
     *
     * @param name internal name
     * @return {@code true} if instances of subclasses can call it
     */
    public boolean hasCopyConstructor(String name) {
        ClassInfo info = find(name);
        if (info == null) {
            return false;
        }
        return info.hasCopyConstructor() || (isLocal(name) && isTarget(name) && !problem(name).isPresent());
    }

    /**
     * Tells whether instances of the class are serializable.
     *
     * @param name internal name
     * @return {@code true} or {@code false}, {@code null} if a supertype is not found
     */
    public Boolean isSerializable(String name) {
        return implementsInterface(name, SERIALIZABLE, new HashSet<>());
    }

    private Boolean implementsInterface(String name, String interfaceName, Set<String> visited) {
        if (interfaceName.equals(name)) {
            return true;
        }
        if (!visited.add(name)) {
            return false;
        }
        ClassInfo info = find(name);
        if (info == null) {
            return null;
        }
        boolean unknown = false;
        for (String type : info.getInterfaces()) {
            Boolean implemented = implementsInterface(type, interfaceName, visited);
            if (Boolean.TRUE.equals(implemented)) {
                return true;
            }
            unknown |= implemented == null;
        }
        if (info.getSuperName() != null) {
            Boolean implemented = implementsInterface(info.getSuperName(), interfaceName, visited);
            if (Boolean.TRUE.equals(implemented)) {
                return true;
            }
            unknown |= implemented == null;
        }
        return unknown ? null : false;
    }

}
