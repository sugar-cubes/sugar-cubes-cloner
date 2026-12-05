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

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import io.github.sugarcubes.cloner.bytecode.AccessFlags;
import io.github.sugarcubes.cloner.bytecode.ClassStructure;

/**
 * Default serial version of a class, computed from its class file as {@code java.io.ObjectStreamClass} computes it from
 * the loaded class (Java Object Serialization Specification, 4.6): a non-private constructor added to a serializable
 * class without {@code serialVersionUID} changes it, so the class gets the field with the value of the original class.
 *
 * @author Maxim Butov
 */
final class SerialVersionUid {

    private static final String CONSTRUCTOR = "<init>";

    private static final String STATIC_INITIALIZER = "<clinit>";

    private static final int CLASS_MODIFIERS = AccessFlags.PUBLIC | AccessFlags.FINAL | AccessFlags.INTERFACE
        | AccessFlags.ABSTRACT;

    private static final int FIELD_MODIFIERS = AccessFlags.PUBLIC | AccessFlags.PRIVATE | AccessFlags.PROTECTED
        | AccessFlags.STATIC | AccessFlags.FINAL | AccessFlags.VOLATILE | AccessFlags.TRANSIENT;

    private static final int METHOD_MODIFIERS = AccessFlags.PUBLIC | AccessFlags.PRIVATE | AccessFlags.PROTECTED
        | AccessFlags.STATIC | AccessFlags.FINAL | AccessFlags.SYNCHRONIZED | AccessFlags.NATIVE | AccessFlags.ABSTRACT
        | AccessFlags.STRICT;

    /**
     * The first bytes of the hash make the serial version.
     */
    private static final int HASH_BYTES = 8;

    private static final int BYTE = 0xFF;

    private SerialVersionUid() {
    }

    /**
     * Computes the default serial version of the class.
     *
     * @param structure structure of the class file
     * @return serial version
     */
    static long compute(ClassStructure structure) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            write(structure, out);
            out.flush();
            byte[] hash = MessageDigest.getInstance("SHA").digest(bytes.toByteArray());
            long version = 0;
            for (int i = Math.min(hash.length, HASH_BYTES) - 1; i >= 0; i--) {
                version = version << Byte.SIZE | (hash[i] & BYTE);
            }
            return version;
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void write(ClassStructure structure, DataOutputStream out) throws IOException {
        out.writeUTF(structure.getName().replace('/', '.'));

        List<ClassStructure.Member> methods = new ArrayList<>();
        List<ClassStructure.Member> constructors = new ArrayList<>();
        boolean staticInitializer = false;
        for (ClassStructure.Member method : structure.getMethods()) {
            if (STATIC_INITIALIZER.equals(method.getName())) {
                staticInitializer = true;
            }
            else if (CONSTRUCTOR.equals(method.getName())) {
                constructors.add(method);
            }
            else {
                methods.add(method);
            }
        }

        int modifiers = classModifiers(structure) & CLASS_MODIFIERS;
        if ((modifiers & AccessFlags.INTERFACE) != 0) {
            modifiers = methods.isEmpty() ? modifiers & ~AccessFlags.ABSTRACT : modifiers | AccessFlags.ABSTRACT;
        }
        out.writeInt(modifiers);

        for (String name : structure.getInterfaces().stream().map(name -> name.replace('/', '.')).sorted()
            .collect(Collectors.toList())) {
            out.writeUTF(name);
        }

        writeFields(structure.getFields(), out);

        if (staticInitializer) {
            out.writeUTF(STATIC_INITIALIZER);
            out.writeInt(AccessFlags.STATIC);
            out.writeUTF("()V");
        }

        constructors.sort(Comparator.comparing(ClassStructure.Member::getDescriptor));
        writeMethods(constructors, out);

        methods.sort(Comparator.comparing(ClassStructure.Member::getName)
            .thenComparing(ClassStructure.Member::getDescriptor));
        writeMethods(methods, out);
    }

    private static void writeFields(List<ClassStructure.Member> declared, DataOutputStream out) throws IOException {
        List<ClassStructure.Member> fields = new ArrayList<>(declared);
        fields.sort(Comparator.comparing(ClassStructure.Member::getName));
        for (ClassStructure.Member field : fields) {
            int fieldModifiers = field.getAccess() & FIELD_MODIFIERS;
            if ((fieldModifiers & AccessFlags.PRIVATE) == 0
                || (fieldModifiers & (AccessFlags.STATIC | AccessFlags.TRANSIENT)) == 0) {
                out.writeUTF(field.getName());
                out.writeInt(fieldModifiers);
                out.writeUTF(field.getDescriptor());
            }
        }
    }

    private static void writeMethods(List<ClassStructure.Member> methods, DataOutputStream out) throws IOException {
        for (ClassStructure.Member method : methods) {
            int methodModifiers = method.getAccess() & METHOD_MODIFIERS;
            if ((methodModifiers & AccessFlags.PRIVATE) == 0) {
                out.writeUTF(method.getName());
                out.writeInt(methodModifiers);
                out.writeUTF(method.getDescriptor().replace('/', '.'));
            }
        }
    }

    /**
     * Returns the modifiers of the class as reflection sees them: those of its entry in {@code InnerClasses} for a
     * nested class, whose class file has other flags, e.g. public for a protected class.
     */
    private static int classModifiers(ClassStructure structure) {
        return structure.getInnerClasses().stream()
            .filter(inner -> structure.getName().equals(inner.getName()))
            .mapToInt(ClassStructure.InnerClass::getAccess)
            .findFirst()
            .orElse(structure.getAccess());
    }

}
