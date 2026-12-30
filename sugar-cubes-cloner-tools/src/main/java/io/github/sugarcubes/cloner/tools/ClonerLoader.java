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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;

import io.github.sugarcubes.cloner.tools.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.tools.enhancement.ClassFiles;

/**
 * Class loader of the cloner of a build, whose engine on the ClassFile API the build tools use.
 *
 * <p>The classes of the engine (see {@link #CLASS_FILE_CLASSES}) come from the cloner, even if the parent sees another
 * one; the rest from the parent first. Every class which the loader defines refers to the package {@code bytecode} of
 * the build tools instead of the one of the cloner: the build tools hold its classes under their own name, and the
 * engine implements their interface.</p>
 *
 * @author Maxim Butov
 */
final class ClonerLoader extends URLClassLoader {

    /**
     * Classes of the engine on the ClassFile API: the engine and its emitter, with their nested classes.
     */
    static final String CLASS_FILE_CLASSES = "io.github.sugarcubes.cloner.platform.ClassFile";

    /**
     * The package {@code bytecode} of the cloner, as a prefix of internal names.
     */
    static final String CLONER_BYTECODE = "io/github/sugarcubes/cloner/bytecode/";

    /**
     * The package {@code bytecode} of the build tools, as a prefix of internal names.
     */
    static final String TOOLS_BYTECODE = BytecodeBackend.class.getName()
        .substring(0, BytecodeBackend.class.getName().lastIndexOf('.') + 1).replace('.', '/');

    private static final int CONSTANT_UTF8 = 1;

    private static final int CONSTANT_INTEGER = 3;

    private static final int CONSTANT_FLOAT = 4;

    private static final int CONSTANT_LONG = 5;

    private static final int CONSTANT_DOUBLE = 6;

    private static final int CONSTANT_CLASS = 7;

    private static final int CONSTANT_STRING = 8;

    private static final int CONSTANT_FIELDREF = 9;

    private static final int CONSTANT_METHODREF = 10;

    private static final int CONSTANT_INTERFACE_METHODREF = 11;

    private static final int CONSTANT_NAME_AND_TYPE = 12;

    private static final int CONSTANT_METHOD_HANDLE = 15;

    private static final int CONSTANT_METHOD_TYPE = 16;

    private static final int CONSTANT_DYNAMIC = 17;

    private static final int CONSTANT_INVOKE_DYNAMIC = 18;

    private static final int CONSTANT_MODULE = 19;

    private static final int CONSTANT_PACKAGE = 20;

    private static final int SHORT = 2;

    private static final int HANDLE = 3;

    private static final int INT = 4;

    private static final int LONG = 8;

    /**
     * Sizes of the constants of the constant pool but {@code CONSTANT_Utf8} by their tags, 0 for unknown tags.
     */
    private static final int[] SIZES = new int[CONSTANT_PACKAGE + 1];

    static {
        registerAsParallelCapable();
        sizes(SHORT, CONSTANT_CLASS, CONSTANT_STRING, CONSTANT_METHOD_TYPE, CONSTANT_MODULE, CONSTANT_PACKAGE);
        sizes(HANDLE, CONSTANT_METHOD_HANDLE);
        sizes(INT, CONSTANT_INTEGER, CONSTANT_FLOAT, CONSTANT_FIELDREF, CONSTANT_METHODREF,
            CONSTANT_INTERFACE_METHODREF, CONSTANT_NAME_AND_TYPE, CONSTANT_DYNAMIC, CONSTANT_INVOKE_DYNAMIC);
        sizes(LONG, CONSTANT_LONG, CONSTANT_DOUBLE);
    }

    /**
     * Creates the loader.
     *
     * @param cloner jar or directory of the cloner
     * @param parent class loader of the build tools
     */
    ClonerLoader(URL cloner, ClassLoader parent) {
        super(new URL[] {cloner}, parent);
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (!name.startsWith(CLASS_FILE_CLASSES)) {
            return super.loadClass(name, resolve);
        }
        synchronized (getClassLoadingLock(name)) {
            Class<?> type = findLoadedClass(name);
            if (type == null) {
                type = findClass(name);
            }
            if (resolve) {
                resolveClass(type);
            }
            return type;
        }
    }

    @Override
    protected Class<?> findClass(String name) throws ClassNotFoundException {
        URL resource = findResource(name.replace('.', '/') + ".class");
        if (resource == null) {
            throw new ClassNotFoundException(name);
        }
        byte[] bytes;
        try (InputStream in = ClassFiles.open(resource)) {
            bytes = relocate(ClassFiles.readAll(in), CLONER_BYTECODE, TOOLS_BYTECODE);
        }
        catch (IOException e) {
            throw new ClassNotFoundException(name, e);
        }
        return defineClass(name, bytes, 0, bytes.length);
    }

    /**
     * Replaces a prefix of internal names in the constant pool of a class file: in the names of classes, in descriptors
     * and in signatures, which are all {@code CONSTANT_Utf8}.
     *
     * @param classFile class file
     * @param from prefix to replace, such as {@code com/acme/}
     * @param to replacement
     * @return class file
     * @throws IOException if the class file ends too early
     * @throws ClassFormatError if the constant pool holds a constant of an unknown kind
     */
    static byte[] relocate(byte[] classFile, String from, String to) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(classFile));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(classFile.length + classFile.length / INT);
        DataOutputStream out = new DataOutputStream(bytes);
        // magic, minor and major versions
        out.writeLong(in.readLong());
        int count = in.readUnsignedShort();
        out.writeShort(count);
        for (int index = 1; index < count; index++) {
            int tag = in.readUnsignedByte();
            out.writeByte(tag);
            if (tag == CONSTANT_UTF8) {
                out.writeUTF(in.readUTF().replace(from, to));
            }
            else {
                int size = constantSize(tag);
                copy(in, out, size);
                if (size == LONG) {
                    // a long and a double take two entries
                    index++;
                }
            }
        }
        copy(in, out, in.available());
        return bytes.toByteArray();
    }

    private static int constantSize(int tag) {
        int size = tag < SIZES.length ? SIZES[tag] : 0;
        if (size == 0) {
            throw new ClassFormatError(String.format("Unknown constant pool tag %d", tag));
        }
        return size;
    }

    private static void sizes(int size, int... tags) {
        for (int tag : tags) {
            SIZES[tag] = size;
        }
    }

    private static void copy(DataInputStream in, DataOutputStream out, int length) throws IOException {
        byte[] buffer = new byte[length];
        in.readFully(buffer);
        out.write(buffer);
    }

}
