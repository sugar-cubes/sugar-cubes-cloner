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
package io.github.sugarcubes.cloner;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.Deflater;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.Inflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Compression in native memory: JDK 8 keeps its address as a number, a copy of it crashes the JVM when both objects
 * free the memory.
 *
 * @author Maxim Butov
 */
class ZipTest {

    private static void assertRefused(Class<?> type, Object object) {
        UncopyableObjectException error =
            Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(object));
        Assertions.assertSame(type, error.getType(), error.getMessage());
    }

    @Test
    void deflaterAndInflaterAreNotCopied() {
        Deflater deflater = new Deflater();
        Inflater inflater = new Inflater();
        try {
            assertRefused(Deflater.class, deflater);
            assertRefused(Inflater.class, inflater);
        }
        finally {
            deflater.end();
            inflater.end();
        }
    }

    @Test
    void streamsAreNotCopied() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream output = new GZIPOutputStream(bytes)) {
            output.write(42);
            Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(output));
        }
        try (GZIPInputStream input = new GZIPInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(input));
            // the original works on
            Assertions.assertEquals(42, input.read());
        }
    }

    @Test
    void openZipFileIsNotCopied(@TempDir Path directory) throws IOException {
        Path path = directory.resolve("test.zip");
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(path))) {
            output.putNextEntry(new ZipEntry("entry"));
        }
        try (ZipFile file = new ZipFile(path.toFile())) {
            assertRefused(ZipFile.class, file);
        }
    }

}
