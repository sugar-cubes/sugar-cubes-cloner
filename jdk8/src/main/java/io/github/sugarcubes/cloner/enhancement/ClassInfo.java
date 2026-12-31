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
import java.util.Objects;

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
     * How a class gives the serial version of its instances.
     */
    public enum SerialVersion {

        /**
         * Computed from the class: it has no field {@code serialVersionUID}.
         */
        COMPUTED,

        /**
         * Declared by the field {@code static final long serialVersionUID}.
         */
        DECLARED,

        /**
         * Computed from the class, which has a field {@code serialVersionUID} ignored by serialization: not static,
         * not final or not {@code long}. The enhancement cannot add the field with the computed value without a clash.
         */
        IGNORED_FIELD;

        /**
         * Returns the kind of the serial version of a class by the field {@code serialVersionUID}.
         *
         * @param declared whether the class has the field
         * @param used whether serialization uses it: static, final and {@code long}
         * @return kind of the serial version
         */
        public static SerialVersion of(boolean declared, boolean used) {
            if (used) {
                return DECLARED;
            }
            return declared ? IGNORED_FIELD : COMPUTED;
        }

    }

    /**
     * Name of the field which overrides the computed serial version.
     */
    public static final String SERIAL_VERSION_UID = "serialVersionUID";

    private static final int STATIC_FINAL = AccessFlags.STATIC | AccessFlags.FINAL;

    private final String name;

    private final int access;

    private final String superName;

    private final List<String> interfaces;

    private final String copyConstructorMarker;

    private final SerialVersion serialVersion;

    private final LanguageInfo language;

    /**
     * Constructor.
     *
     * @param name internal name
     * @param access access flags of the class
     * @param superName internal name of the superclass, {@code null} for {@code Object}
     * @param interfaces internal names of the interfaces
     * @param copyConstructorMarker internal name of the marker of the copy constructor, {@code null} if the class has
     *     none
     * @param serialVersion how the class gives its serial version
     */
    public ClassInfo(String name, int access, String superName, List<String> interfaces,
        String copyConstructorMarker, SerialVersion serialVersion) {
        this(name, access, superName, interfaces, copyConstructorMarker, serialVersion, LanguageInfo.NONE);
    }

    /**
     * Constructor.
     *
     * @param name internal name
     * @param access access flags of the class
     * @param superName internal name of the superclass, {@code null} for {@code Object}
     * @param interfaces internal names of the interfaces
     * @param copyConstructorMarker internal name of the marker of the copy constructor, {@code null} if the class has
     *     none
     * @param serialVersion how the class gives its serial version
     * @param language what the class file tells about Kotlin and Scala
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public ClassInfo(String name, int access, String superName, List<String> interfaces,
        String copyConstructorMarker, SerialVersion serialVersion, LanguageInfo language) {
        this.language = language;
        this.name = name;
        this.access = access;
        this.superName = superName;
        this.interfaces = Collections.unmodifiableList(interfaces);
        this.copyConstructorMarker = copyConstructorMarker;
        this.serialVersion = serialVersion;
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
        String marker = structure.getMethods().stream()
            .filter(method -> "<init>".equals(method.getName()))
            .map(method -> CopyConstructorNames.markerOf(name, method.getDescriptor()))
            .filter(Objects::nonNull)
            .findFirst().orElse(null);
        boolean declared = false;
        boolean used = false;
        for (ClassStructure.Member field : structure.getFields()) {
            if (SERIAL_VERSION_UID.equals(field.getName())) {
                declared = true;
                used |= (field.getAccess() & STATIC_FINAL) == STATIC_FINAL && "J".equals(field.getDescriptor());
            }
        }
        return new ClassInfo(name, structure.getAccess(), structure.getSuperName(), structure.getInterfaces(),
            marker, SerialVersion.of(declared, used), LanguageInfo.of(structure));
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
        return copyConstructorMarker != null;
    }

    /**
     * Returns the marker of the copy constructor, the type of its first parameter.
     *
     * @return internal name of the marker, {@code null} if the class has no copy constructor
     */
    String getCopyConstructorMarker() {
        return copyConstructorMarker;
    }

    /**
     * Tells how the class gives its serial version.
     *
     * @return kind of the serial version
     */
    public SerialVersion getSerialVersion() {
        return serialVersion;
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
