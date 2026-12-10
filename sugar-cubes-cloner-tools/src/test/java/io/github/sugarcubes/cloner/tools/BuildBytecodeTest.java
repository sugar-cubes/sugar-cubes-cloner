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
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import io.github.sugarcubes.cloner.tools.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.tools.bytecode.ClassStructure;

/**
 * The engine of a build: the ClassFile API of the cloner on the classpath on JDK 24+, ASM otherwise or if the engine of
 * the cloner does not fit.
 */
class BuildBytecodeTest {

    private static final String CLASS_FILE_BACKEND = "io/github/sugarcubes/cloner/platform/ClassFileBytecodeBackend";

    private static boolean classFileApi() {
        return Samples.expectedEngine().equals("ClassFile API");
    }

    @Test
    void withoutClonerAsm() {
        try (BuildBytecode bytecode = BuildBytecode.forClasspath(Collections.emptyList())) {
            Assertions.assertEquals("ASM", bytecode.getName());
            Assertions.assertSame(BuildBytecode.ASM, bytecode.getBackend());
        }
    }

    @Test
    void engineOfTheClonerOnTheClasspath() throws IOException {
        try (BuildBytecode bytecode = BuildBytecode.forClasspath(Samples.classpath())) {
            Assertions.assertEquals(Samples.expectedEngine(), bytecode.getName());
            ClassStructure structure = bytecode.getBackend().read(classFile(BuildBytecodeTest.class));
            Assertions.assertEquals(Type.getInternalName(BuildBytecodeTest.class), structure.getName());
            Assertions.assertEquals(Samples.expectedEngine(), bytecode.getName());
        }
    }

    @Test
    void clonerFoundByItsClass() {
        URI jar = Samples.classpath().get(0).toURI();
        URI clonerClass = URI.create("jar:" + jar + "!/" + BuildBytecode.CLONER_CLASS);

        try (BuildBytecode bytecode = BuildBytecode.forClonerClass(clonerClass)) {
            Assertions.assertEquals(Samples.expectedEngine(), bytecode.getName());
        }
        try (BuildBytecode bytecode = BuildBytecode.forClonerClass(URI.create("http://example.com/Cloners.class"))) {
            Assertions.assertEquals("ASM", bytecode.getName());
        }
    }

    @Test
    void engineOfAnOldClonerIsNotUsed(@TempDir Path dir) throws IOException {
        Assumptions.assumeTrue(classFileApi(), "JDK 24+");
        // a class of the name which does not implement the engine of the build tools
        File cloner = jar(dir, engine(false));

        try (BuildBytecode bytecode = BuildBytecode.forClasspath(Collections.singletonList(cloner))) {
            Assertions.assertEquals("ASM", bytecode.getName());
        }
    }

    @Test
    void engineWhichFailsToLinkGivesWayToAsm(@TempDir Path dir) throws IOException {
        Assumptions.assumeTrue(classFileApi(), "JDK 24+");
        File cloner = jar(dir, engine(true));

        try (BuildBytecode bytecode = BuildBytecode.forClasspath(Collections.singletonList(cloner))) {
            Assertions.assertEquals("ClassFile API", bytecode.getName());
            ClassStructure structure = bytecode.getBackend().read(classFile(BuildBytecodeTest.class));
            Assertions.assertEquals(Type.getInternalName(BuildBytecodeTest.class), structure.getName());
            Assertions.assertEquals("ASM", bytecode.getName());
        }
    }

    private static byte[] classFile(Class<?> type) throws IOException {
        try (InputStream in = type.getResourceAsStream(type.getSimpleName() + ".class")) {
            return io.github.sugarcubes.cloner.tools.enhancement.ClassFiles.readAll(in);
        }
    }

    /**
     * A class named as the engine of the cloner, not public as in the cloner, implementing the engine of the cloner
     * (the build tools hold it under their name) whose methods throw {@link NoSuchMethodError}, or implementing
     * nothing.
     */
    private static byte[] engine(boolean implementing) {
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        String[] interfaces = implementing ? new String[] {clonerName(Type.getInternalName(BytecodeBackend.class))}
            : null;
        writer.visit(Opcodes.V1_8, Opcodes.ACC_FINAL | Opcodes.ACC_SUPER, CLASS_FILE_BACKEND, null,
            "java/lang/Object", interfaces);
        MethodVisitor constructor = writer.visitMethod(0, "<init>", "()V", null, null);
        constructor.visitCode();
        constructor.visitVarInsn(Opcodes.ALOAD, 0);
        constructor.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        constructor.visitInsn(Opcodes.RETURN);
        constructor.visitMaxs(0, 0);
        constructor.visitEnd();
        if (implementing) {
            for (java.lang.reflect.Method method : BytecodeBackend.class.getMethods()) {
                MethodVisitor code = writer.visitMethod(Opcodes.ACC_PUBLIC, method.getName(),
                    clonerName(Type.getMethodDescriptor(method)), null, null);
                code.visitCode();
                code.visitTypeInsn(Opcodes.NEW, "java/lang/NoSuchMethodError");
                code.visitInsn(Opcodes.DUP);
                code.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/NoSuchMethodError", "<init>", "()V", false);
                code.visitInsn(Opcodes.ATHROW);
                code.visitMaxs(0, 0);
                code.visitEnd();
            }
        }
        writer.visitEnd();
        return writer.toByteArray();
    }

    /**
     * Returns the name or the descriptor with the package {@code bytecode} of the cloner instead of the one of the
     * build tools.
     */
    private static String clonerName(String name) {
        return name.replace(ClonerLoader.TOOLS_BYTECODE, ClonerLoader.CLONER_BYTECODE);
    }

    private static File jar(Path dir, byte[] engine) throws IOException {
        Path jar = dir.resolve("cloner.jar");
        try (OutputStream out = Files.newOutputStream(jar); ZipOutputStream zip = new ZipOutputStream(out)) {
            for (String name : List.of(BuildBytecode.CLONER_CLASS, CLASS_FILE_BACKEND + ".class")) {
                zip.putNextEntry(new ZipEntry(name));
                // the class of the cloner is not loaded, only found
                zip.write(name.equals(BuildBytecode.CLONER_CLASS) ? new byte[0] : engine);
                zip.closeEntry();
            }
        }
        return jar.toFile();
    }

}
