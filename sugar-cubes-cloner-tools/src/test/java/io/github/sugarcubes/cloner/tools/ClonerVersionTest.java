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

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;

import io.github.sugarcubes.cloner.tools.enhancement.CopyConstructorEnhancer;

/**
 * The cloner of a compilation against the build tools: the copy constructors of the tools call methods of the cloner,
 * so a cloner older than the tools is refused at build time instead of failing with {@link NoSuchMethodError} at the
 * first clone.
 */
class ClonerVersionTest {

    private static final String CONTEXT = "Lio/github/sugarcubes/cloner/CopyContext;";

    private static final String OBJECT = "Ljava/lang/Object;";

    @Test
    void clonerOfTheBuildIsAccepted() {
        try (BuildBytecode bytecode = BuildBytecode.forClasspath(Samples.classpath())) {
            Assertions.assertFalse(bytecode.getClonerProblem().isPresent());
        }
    }

    @Test
    void buildWithoutClonerIsAccepted() {
        try (BuildBytecode bytecode = BuildBytecode.forClasspath(Collections.emptyList())) {
            Assertions.assertFalse(bytecode.getClonerProblem().isPresent());
        }
    }

    @Test
    void olderClonerIsRefused(@TempDir Path dir) throws IOException {
        File cloner = oldCloner(dir);

        try (BuildBytecode bytecode = BuildBytecode.forClasspath(Collections.singletonList(cloner))) {
            String problem = bytecode.getClonerProblem().orElseThrow(AssertionError::new);
            Assertions.assertTrue(problem.contains("older than the build tools"), problem);
        }
    }

    @Test
    void pluginsFailTheBuildWithAnOlderCloner(@TempDir Path dir) throws IOException {
        File cloner = oldCloner(dir);
        Path classes = Files.createDirectory(dir.resolve("classes"));

        BuildToolsException e = Assertions.assertThrows(BuildToolsException.class, () -> ClassesDirectoryEnhancer
            .enhance(classes, Collections.singletonList(cloner), List.of("com.acme.**"), warning -> { }));

        Assertions.assertTrue(e.getMessage().contains("NoSuchMethodError"), e.getMessage());
    }

    /**
     * A jar with the classes by which the build tools know a cloner, as of the version 2.3.0: its
     * {@code CopyConstructors} has {@code copy()} without the name and the descriptor of the field.
     */
    private static File oldCloner(Path dir) throws IOException {
        ClassWriter writer = new ClassWriter(0);
        writer.visit(Opcodes.V1_8, Opcodes.ACC_PUBLIC | Opcodes.ACC_FINAL | Opcodes.ACC_SUPER,
            CopyConstructorEnhancer.calledClass(), null, "java/lang/Object", null);
        int access = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_NATIVE;
        writer.visitMethod(access, "register", "(" + CONTEXT + OBJECT + ")V", null, null).visitEnd();
        writer.visitMethod(access, "copy", "(" + CONTEXT + OBJECT + OBJECT + "Ljava/lang/Class;)" + OBJECT, null, null)
            .visitEnd();
        writer.visitEnd();
        Path jar = dir.resolve("cloner.jar");
        try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(out)) {
            // the class of the cloner is not loaded, only found
            zip.putNextEntry(new ZipEntry(BuildBytecode.CLONER_CLASS));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry(CopyConstructorEnhancer.calledClass() + ".class"));
            zip.write(writer.toByteArray());
            zip.closeEntry();
        }
        return jar.toFile();
    }

}
