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

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Structure of a class file read by a {@link BytecodeBackend}: what the cloner needs to decide about a class and to
 * add members to it, without the code of its methods.
 *
 * @author Maxim Butov
 */
public final class ClassStructure {

    /**
     * Field or method.
     */
    public static final class Member {

        private final int access;

        private final String name;

        private final String descriptor;

        /**
         * Creates the member.
         *
         * @param access access flags
         * @param name name
         * @param descriptor descriptor
         */
        public Member(int access, String name, String descriptor) {
            this.access = access;
            this.name = name;
            this.descriptor = descriptor;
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
         * Returns the name.
         *
         * @return name
         */
        public String getName() {
            return name;
        }

        /**
         * Returns the descriptor.
         *
         * @return descriptor
         */
        public String getDescriptor() {
            return descriptor;
        }

        /**
         * Tells whether the member has the access flag.
         *
         * @param flag access flag
         * @return {@code true} if the flag is set
         */
        public boolean is(int flag) {
            return (access & flag) != 0;
        }

    }

    /**
     * Entry of the {@code InnerClasses} attribute.
     */
    public static final class InnerClass {

        private final String name;

        private final String outerName;

        private final int access;

        /**
         * Creates the entry.
         *
         * @param name internal name of the inner class
         * @param outerName internal name of the outer class, {@code null} for local and anonymous classes
         * @param access access flags of the inner class as declared in the source
         */
        public InnerClass(String name, String outerName, int access) {
            this.name = name;
            this.outerName = outerName;
            this.access = access;
        }

        /**
         * Returns the internal name of the inner class.
         *
         * @return internal name
         */
        public String getName() {
            return name;
        }

        /**
         * Returns the internal name of the outer class.
         *
         * @return internal name or {@code null}
         */
        public String getOuterName() {
            return outerName;
        }

        /**
         * Returns the access flags declared in the source.
         *
         * @return access flags
         */
        public int getAccess() {
            return access;
        }

    }

    private final int majorVersion;

    private final int access;

    private final String name;

    private final String superName;

    private final List<String> interfaces;

    private final List<Member> fields;

    private final List<Member> methods;

    private final List<InnerClass> innerClasses;

    private final Map<String, Map<String, Object>> annotations;

    /**
     * Creates the structure.
     *
     * @param majorVersion major version of the class file
     * @param access access flags
     * @param name internal name
     * @param superName internal name of the superclass, {@code null} for {@code Object} and modules
     * @param interfaces internal names of the interfaces
     * @param fields fields
     * @param methods methods and constructors
     * @param innerClasses entries of the {@code InnerClasses} attribute
     * @param annotations class annotations visible at runtime by descriptors: their elements of primitive or
     *     {@link String} values by names
     */
    @SuppressWarnings("checkstyle:ParameterNumber")
    public ClassStructure(int majorVersion, int access, String name, String superName, List<String> interfaces,
        List<Member> fields, List<Member> methods, List<InnerClass> innerClasses,
        Map<String, Map<String, Object>> annotations) {
        this.majorVersion = majorVersion;
        this.access = access;
        this.name = name;
        this.superName = superName;
        this.interfaces = Collections.unmodifiableList(interfaces);
        this.fields = Collections.unmodifiableList(fields);
        this.methods = Collections.unmodifiableList(methods);
        this.innerClasses = Collections.unmodifiableList(innerClasses);
        this.annotations = Collections.unmodifiableMap(annotations);
    }

    /**
     * Returns the major version of the class file.
     *
     * @return major version, e.g. {@code 52} for Java 8
     */
    public int getMajorVersion() {
        return majorVersion;
    }

    /**
     * Returns the access flags of the class file.
     *
     * @return access flags
     */
    public int getAccess() {
        return access;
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
     * Returns the internal name of the superclass.
     *
     * @return internal name or {@code null}
     */
    public String getSuperName() {
        return superName;
    }

    /**
     * Returns the internal names of the interfaces.
     *
     * @return interfaces
     */
    public List<String> getInterfaces() {
        return interfaces;
    }

    /**
     * Returns the fields.
     *
     * @return fields
     */
    public List<Member> getFields() {
        return fields;
    }

    /**
     * Returns the methods and constructors.
     *
     * @return methods
     */
    public List<Member> getMethods() {
        return methods;
    }

    /**
     * Returns the entries of the {@code InnerClasses} attribute.
     *
     * @return entries
     */
    public List<InnerClass> getInnerClasses() {
        return innerClasses;
    }

    /**
     * Returns the elements of a class annotation visible at runtime.
     *
     * @param descriptor descriptor of the annotation type
     * @return elements of primitive or {@link String} values by names, or {@code null} if the class has no such
     *     annotation
     */
    public Map<String, Object> getAnnotation(String descriptor) {
        return annotations.get(descriptor);
    }

    /**
     * Tells whether the class has the access flag.
     *
     * @param flag access flag
     * @return {@code true} if the flag is set
     */
    public boolean is(int flag) {
        return (access & flag) != 0;
    }

}
