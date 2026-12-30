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
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;

/**
 * Reading of class files on JDK 8.
 *
 * @author Maxim Butov
 */
public final class ClassFiles {

    private static final int BUFFER_SIZE = 8192;

    private static final int MAJOR_VERSION_OFFSET = 6;

    /**
     * The first bytes of every class file.
     */
    private static final byte[] MAGIC = {(byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE};

    private static final int BYTE = 0xFF;

    private ClassFiles() {
    }

    /**
     * Tells whether the bytes begin as a class file does: the magic number and the version.
     *
     * @param bytes content of a file
     * @return {@code false} for an empty file or a file of another kind
     */
    public static boolean isClassFile(byte[] bytes) {
        if (bytes.length <= MAJOR_VERSION_OFFSET + 1) {
            return false;
        }
        for (int k = 0; k < MAGIC.length; k++) {
            if (bytes[k] != MAGIC[k]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns the major version of a class file.
     *
     * @param bytes class file
     * @return major version, e.g. {@code 52} for Java 8
     */
    public static int majorVersion(byte[] bytes) {
        return (bytes[MAJOR_VERSION_OFFSET] & BYTE) << Byte.SIZE | (bytes[MAJOR_VERSION_OFFSET + 1] & BYTE);
    }

    /**
     * Opens the resource past the cache of the JVM for the connections to jars: the cache would keep a jar open and
     * give the old content of a jar which is built again while the JVM lives, e.g. in a daemon of a build tool.
     *
     * @param resource resource
     * @return stream
     * @throws IOException if the resource cannot be read
     */
    public static InputStream open(URL resource) throws IOException {
        URLConnection connection = resource.openConnection();
        connection.setUseCaches(false);
        return connection.getInputStream();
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
