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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

import org.objectweb.asm.ClassReader;

/**
 * Reading of class files on JDK 8.
 *
 * @author Maxim Butov
 */
public final class ClassFiles {

    private static final int BUFFER_SIZE = 8192;

    private static final int MAJOR_VERSION_OFFSET = 6;

    private static final int BYTE = 0xFF;

    private ClassFiles() {
    }

    /**
     * Returns the major version of a class file.
     *
     * @param bytes class file
     * @return major version, e.g. {@code 52} for Java 8
     */
    public static int majorVersion(byte[] bytes) {
        return (bytes[MAJOR_VERSION_OFFSET] & BYTE) << Byte.SIZE | bytes[MAJOR_VERSION_OFFSET + 1] & BYTE;
    }

    /**
     * Tells whether the bytecode library of the build tools reads the class file: a class of a newer Java version
     * is skipped instead of failing the build, the cloner copies it as usual.
     *
     * @param bytes class file
     * @return {@code true} if the class file can be read
     */
    public static boolean isSupported(byte[] bytes) {
        try {
            new ClassReader(bytes);
            return true;
        }
        catch (IllegalArgumentException e) {
            // Unsupported class file major version
            return false;
        }
    }

    /**
     * Reads the stream fully, {@code InputStream.readAllBytes()} appeared in JDK 9.
     *
     * @param in stream
     * @return bytes
     * @throws IOException if reading fails
     */
    public static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[BUFFER_SIZE];
        for (int count; (count = in.read(buffer)) > 0; ) {
            out.write(buffer, 0, count);
        }
        return out.toByteArray();
    }

}
