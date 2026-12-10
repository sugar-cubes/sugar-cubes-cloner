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

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Opcodes;

import io.github.sugarcubes.cloner.tools.bytecode.FieldSpec;
import io.github.sugarcubes.cloner.tools.enhancement.ClassFiles;

/**
 * Relocation of the classes of the cloner which the build tools load: the names of a package in the constant pool.
 */
class ClonerLoaderTest {

    @Test
    void namesAreRelocatedAfterConstantsOfEveryKind() throws IOException {
        byte[] relocated = ClonerLoader.relocate(classFile(Sample.class), ClonerLoader.TOOLS_BYTECODE,
            "com/acme/bytecode/");

        Map<String, Object> fields = new HashMap<>();
        new ClassReader(relocated).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public FieldVisitor visitField(int access, String name, String descriptor, String signature,
                Object value) {
                fields.put(name, value != null ? value : descriptor);
                return null;
            }
        }, 0);

        Assertions.assertEquals("Lcom/acme/bytecode/FieldSpec;", fields.get("field"));
        Assertions.assertEquals(Sample.LONG, fields.get("LONG"));
        Assertions.assertEquals(Sample.DOUBLE, fields.get("DOUBLE"));
        Assertions.assertEquals(Sample.FLOAT, fields.get("FLOAT"));
        Assertions.assertEquals(Sample.INT, fields.get("INT"));
    }

    @Test
    void unknownConstantIsRejected() {
        // magic, minor and major versions, two entries of the constant pool, the first of the tag 99
        byte[] classFile = {(byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE, 0, 0, 0, 52, 0, 2, 99};

        Assertions.assertThrows(ClassFormatError.class,
            () -> ClonerLoader.relocate(classFile, ClonerLoader.TOOLS_BYTECODE, "com/acme/bytecode/"));
    }

    private static byte[] classFile(Class<?> type) throws IOException {
        String name = type.getName();
        try (InputStream in = type.getResourceAsStream(name.substring(name.lastIndexOf('.') + 1) + ".class")) {
            return ClassFiles.readAll(in);
        }
    }

    /**
     * Constants of every kind before and after the name to relocate: the long and the double take two entries.
     */
    @SuppressWarnings("unused")
    static final class Sample {

        static final long LONG = 1L << 40;

        static final double DOUBLE = Math.PI;

        static final float FLOAT = 1.5f;

        static final int INT = 1 << 20;

        static final String STRING = "string";

        FieldSpec field;

        Supplier<String> lambda() {
            // invokedynamic: a method handle, a method type
            return () -> STRING + field;
        }

    }

}
