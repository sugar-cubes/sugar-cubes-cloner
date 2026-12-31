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

import io.github.sugarcubes.cloner.bytecode.AccessFlags;

/**
 * Writes the class file of the marker of copy constructors, which the build tools add to the packages of the enhanced
 * classes.
 *
 * <pre>
 * &#64;Retention(RetentionPolicy.RUNTIME)
 * &#64;Target(ElementType.CONSTRUCTOR)
 * &#64;interface $CopyConstructor {
 *     int contract();
 *     Class cloner();
 *     Class superMarker();
 *     String[] fields();
 * }
 * </pre>
 *
 * <p>The file depends only on the name of the marker: neither the bytecode engine nor the version of Java changes it, so
 * a build writes the same bytes again. The class is synthetic, tools which show or measure classes skip it.</p>
 *
 * @author Maxim Butov
 */
final class MarkerClassFile {

    private static final int MAGIC = 0xCAFEBABE;

    /**
     * Java 5, the oldest version of the classes which get copy constructors.
     */
    private static final int VERSION = 49;

    private static final int UTF8 = 1;

    private static final int CLASS = 7;

    private static final int CLASS_ACCESS = AccessFlags.INTERFACE | AccessFlags.ABSTRACT | AccessFlags.ANNOTATION
        | AccessFlags.SYNTHETIC;

    private static final int METHOD_ACCESS = AccessFlags.PUBLIC | AccessFlags.ABSTRACT;

    /**
     * Descriptor of an element whose value is a class.
     */
    private static final String CLASS_GETTER = "()Ljava/lang/Class;";

    /**
     * Names and descriptors of the elements.
     */
    private static final String[][] ELEMENTS = {
        {CopyConstructorNames.CONTRACT_ELEMENT, "()I"},
        {CopyConstructorNames.CLONER_ELEMENT, CLASS_GETTER},
        {CopyConstructorNames.SUPER_MARKER_ELEMENT, CLASS_GETTER},
        {CopyConstructorNames.FIELDS_ELEMENT, "()[Ljava/lang/String;"},
    };

    private final ByteArrayOutputStream pool = new ByteArrayOutputStream();

    private final DataOutputStream constants = new DataOutputStream(pool);

    private int lastConstant;

    private MarkerClassFile() {
    }

    /**
     * Returns the class file.
     *
     * @param marker internal name of the marker
     * @return class file
     */
    static byte[] of(String marker) {
        try {
            return new MarkerClassFile().write(marker);
        }
        catch (IOException e) {
            // the streams are in the memory
            throw new UncheckedIOException(e);
        }
    }

    private byte[] write(String marker) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream body = new DataOutputStream(bytes);
        body.writeShort(CLASS_ACCESS);
        body.writeShort(type(marker));
        body.writeShort(type(ClassHierarchy.OBJECT));
        writeShorts(body, 1, type("java/lang/annotation/Annotation"));
        // no fields, methods without attributes, one attribute of the class
        writeShorts(body, 0, ELEMENTS.length);
        for (String[] element : ELEMENTS) {
            writeShorts(body, METHOD_ACCESS, utf8(element[0]), utf8(element[1]), 0);
        }
        writeShorts(body, 1, utf8("RuntimeVisibleAnnotations"));
        byte[] annotations = annotations();
        body.writeInt(annotations.length);
        body.write(annotations);

        ByteArrayOutputStream result = new ByteArrayOutputStream();
        DataOutputStream file = new DataOutputStream(result);
        file.writeInt(MAGIC);
        writeShorts(file, 0, VERSION, lastConstant + 1);
        pool.writeTo(file);
        bytes.writeTo(file);
        return result.toByteArray();
    }

    /**
     * The annotations {@code Retention} and {@code Target}.
     */
    private byte[] annotations() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        int value = utf8("value");
        writeShorts(out, 2, utf8("Ljava/lang/annotation/Retention;"), 1, value);
        writeEnum(out, "Ljava/lang/annotation/RetentionPolicy;", "RUNTIME");
        writeShorts(out, utf8("Ljava/lang/annotation/Target;"), 1, value);
        out.writeByte('[');
        writeShorts(out, 1);
        writeEnum(out, "Ljava/lang/annotation/ElementType;", "CONSTRUCTOR");
        return bytes.toByteArray();
    }

    private void writeEnum(DataOutputStream out, String descriptor, String constant) throws IOException {
        out.writeByte('e');
        writeShorts(out, utf8(descriptor), utf8(constant));
    }

    private static void writeShorts(DataOutputStream out, int... values) throws IOException {
        for (int value : values) {
            out.writeShort(value);
        }
    }

    private int type(String internalName) throws IOException {
        int name = utf8(internalName);
        constants.writeByte(CLASS);
        constants.writeShort(name);
        return ++lastConstant;
    }

    /**
     * Adds a string to the constant pool: a string used twice is there twice, which the format allows.
     */
    private int utf8(String value) throws IOException {
        constants.writeByte(UTF8);
        constants.writeUTF(value);
        return ++lastConstant;
    }

}
