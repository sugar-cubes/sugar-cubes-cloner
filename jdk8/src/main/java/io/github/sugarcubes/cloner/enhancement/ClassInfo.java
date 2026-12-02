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

import java.util.Collections;
import java.util.List;

import io.github.sugarcubes.cloner.bytecode.AccessFlags;
import io.github.sugarcubes.cloner.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.bytecode.ClassStructure;

/**
 * What the enhancement needs to know about a class: its kind, superclass, interfaces and whether it already has a copy
 * constructor.
 *
 * @author Maxim Butov
 */
public final class ClassInfo {

    /**
     * Name of the field which overrides the computed serial version.
     */
    static final String SERIAL_VERSION_UID = "serialVersionUID";

    private final String name;

    private final int access;

    private final String superName;

    private final List<String> interfaces;

    private final boolean copyConstructor;

    private final boolean serialVersionUid;

    private final LanguageInfo language;

    /**
     * Constructor.
     *
     * @param name internal name
     * @param access access flags of the class
     * @param superName internal name of the superclass, {@code null} for {@code Object}
     * @param interfaces internal names of the interfaces
     * @param copyConstructor whether the class has a copy constructor
     * @param serialVersionUid whether the class declares {@code serialVersionUID}
     */
    public ClassInfo(String name, int access, String superName, List<String> interfaces, boolean copyConstructor,
        boolean serialVersionUid) {
        this(name, access, superName, interfaces, copyConstructor, serialVersionUid, LanguageInfo.NONE);
    }

    /**
     * Constructor.
     *
     * @param name internal name
     * @param access access flags of the class
     * @param superName internal name of the superclass, {@code null} for {@code Object}
     * @param interfaces internal names of the interfaces
     * @param copyConstructor whether the class has a copy constructor
     * @param serialVersionUid whether the class declares {@code serialVersionUID}
     * @param language what the class file tells about Kotlin and Scala
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public ClassInfo(String name, int access, String superName, List<String> interfaces, boolean copyConstructor,
        boolean serialVersionUid, LanguageInfo language) {
        this.language = language;
        this.name = name;
        this.access = access;
        this.superName = superName;
        this.interfaces = Collections.unmodifiableList(interfaces);
        this.copyConstructor = copyConstructor;
        this.serialVersionUid = serialVersionUid;
    }

    /**
     * Reads the information from a class file.
     *
     * @param bytes class file
     * @param backend engine which reads it
     * @return class information
     */
    public static ClassInfo read(byte[] bytes, BytecodeBackend backend) {
        return of(backend.read(bytes));
    }

    /**
     * Returns the information of the structure of a class file.
     *
     * @param structure structure of the class file
     * @return class information
     */
    public static ClassInfo of(ClassStructure structure) {
        String name = structure.getName();
        String descriptor = CopyConstructorNames.descriptor(name);
        boolean copyConstructor = structure.getMethods().stream()
            .anyMatch(method -> "<init>".equals(method.getName()) && descriptor.equals(method.getDescriptor()));
        boolean serialVersionUid = structure.getFields().stream()
            .anyMatch(field -> SERIAL_VERSION_UID.equals(field.getName()) && field.is(AccessFlags.STATIC));
        return new ClassInfo(name, structure.getAccess(), structure.getSuperName(), structure.getInterfaces(),
            copyConstructor, serialVersionUid, LanguageInfo.of(structure));
    }

    /**
     * Returns the internal name.
     *
     * @return internal name
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the access flags.
     *
     * @return access flags
     */
    public int getAccess() {
        return access;
    }

    /**
     * Returns the internal name of the superclass.
     *
     * @return internal name or {@code null} for {@code Object}
     */
    public String getSuperName() {
        return superName;
    }

    /**
     * Returns the internal names of the interfaces.
     *
     * @return internal names
     */
    public List<String> getInterfaces() {
        return interfaces;
    }

    /**
     * Tells whether the class has a copy constructor.
     *
     * @return {@code true} if it has
     */
    public boolean hasCopyConstructor() {
        return copyConstructor;
    }

    /**
     * Tells whether the class declares {@code serialVersionUID}.
     *
     * @return {@code true} if it declares
     */
    public boolean declaresSerialVersionUid() {
        return serialVersionUid;
    }

    /**
     * Returns what the class file tells about Kotlin and Scala.
     *
     * @return language information, {@link LanguageInfo#NONE} for other classes
     */
    public LanguageInfo getLanguage() {
        return language;
    }

    /**
     * Tells whether the flag is set.
     *
     * @param flag access flag
     * @return {@code true} if set
     */
    public boolean is(int flag) {
        return (access & flag) != 0;
    }

}
