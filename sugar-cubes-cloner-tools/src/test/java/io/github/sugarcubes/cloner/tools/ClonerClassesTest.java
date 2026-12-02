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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;

/**
 * The classes of the cloner copied into the build tools: Java 8 class files, which reference only the JDK, ASM and
 * each other, so the build tools need no other class of the cloner.
 */
class ClonerClassesTest {

    private static final int CONSTANT_UTF8 = 1;

    private static final int CONSTANT_CLASS = 7;

    private static final int CONSTANT_STRING = 8;

    private static final int JAVA_8 = 52;

    private static final Pattern TYPE_IN_DESCRIPTOR = Pattern.compile("L([\\w/$]+);");

    private static final List<String> ALLOWED = List.of("java/", "org/objectweb/asm/",
        "io/github/sugarcubes/cloner/bytecode/", "io/github/sugarcubes/cloner/enhancement/");

    @Test
    void copiedClassesNeedOnlyTheJdkAsmAndEachOther() throws IOException {
        Path root = Paths.get(System.getProperty("cloner.classes"));
        List<Path> files;
        try (Stream<Path> walk = Files.walk(root)) {
            files = walk.filter(file -> file.toString().endsWith(".class")).collect(Collectors.toList());
        }
        Set<String> names = files.stream()
            .map(file -> root.relativize(file).toString().replace('\\', '/').replaceAll("\\.class$", ""))
            .collect(Collectors.toSet());
        Assertions.assertTrue(names.contains("io/github/sugarcubes/cloner/enhancement/CopyConstructorEnhancer"));
        Assertions.assertTrue(names.contains("io/github/sugarcubes/cloner/bytecode/AsmBytecodeBackend"));

        for (Path file : files) {
            byte[] bytes = Files.readAllBytes(file);
            Assertions.assertEquals(JAVA_8, (bytes[6] & 0xFF) << 8 | bytes[7] & 0xFF, file.toString());
            for (String type : referencedTypes(bytes)) {
                Assertions.assertTrue(ALLOWED.stream().anyMatch(type::startsWith),
                    String.format("%s references %s", file, type));
            }
        }
    }

    /**
     * Returns the classes of the constant pool and the classes of the descriptors; string literals are data.
     */
    private static Set<String> referencedTypes(byte[] bytes) {
        ClassReader reader = new ClassReader(bytes);
        char[] buffer = new char[reader.getMaxStringLength()];
        Set<Integer> literals = new HashSet<>();
        for (int i = 1; i < reader.getItemCount(); i++) {
            int offset = reader.getItem(i);
            if (offset != 0 && bytes[offset - 1] == CONSTANT_STRING) {
                literals.add(reader.readUnsignedShort(offset));
            }
        }
        Set<String> types = new HashSet<>();
        for (int i = 1; i < reader.getItemCount(); i++) {
            int offset = reader.getItem(i);
            if (offset == 0) {
                // the second slot of a long or a double
                continue;
            }
            int tag = bytes[offset - 1];
            if (tag == CONSTANT_CLASS) {
                String name = reader.readUTF8(offset, buffer);
                types.add(name.startsWith("[") ? arrayElement(name) : name);
            }
            else if (tag == CONSTANT_UTF8 && !literals.contains(i)) {
                // descriptors and signatures; modified UTF-8 is ASCII for names of classes
                int length = (bytes[offset] & 0xFF) << 8 | bytes[offset + 1] & 0xFF;
                Matcher matcher = TYPE_IN_DESCRIPTOR.matcher(new String(bytes, offset + 2, length,
                    StandardCharsets.UTF_8));
                while (matcher.find()) {
                    types.add(matcher.group(1));
                }
            }
        }
        types.remove(null);
        return types;
    }

    private static String arrayElement(String descriptor) {
        Matcher matcher = TYPE_IN_DESCRIPTOR.matcher(descriptor);
        return matcher.find() ? matcher.group(1) : "java/lang/Object";
    }

}
