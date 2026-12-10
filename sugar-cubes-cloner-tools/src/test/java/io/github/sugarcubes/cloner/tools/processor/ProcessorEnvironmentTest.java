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
package io.github.sugarcubes.cloner.tools.processor;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.sugarcubes.cloner.tools.BuildBytecode;
import io.github.sugarcubes.cloner.tools.enhancement.ClassInfo;

/**
 * The processor in compilations which differ from the usual one: masks written by hand, no class output directory,
 * the module path.
 */
class ProcessorEnvironmentTest {

    private static final String TARGETS = "-A" + CopyConstructorProcessor.TARGETS + "=";

    private static Path source(Path root, String relative, String text) throws Exception {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.write(file, text.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    /**
     * Compiles the sources under the root with the processor, returns the result and the diagnostics.
     */
    private static List<Diagnostic<? extends JavaFileObject>> compile(Path root, boolean succeeds, String... options)
        throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8);
             Stream<Path> sources = Files.walk(root)) {
            List<File> list = sources.filter(path -> path.toString().endsWith(".java")).map(Path::toFile)
                .collect(Collectors.toList());
            List<String> arguments = new ArrayList<>(Arrays.asList("-encoding", "UTF-8"));
            arguments.addAll(Arrays.asList(options));
            JavaCompiler.CompilationTask task = compiler.getTask(null, files, diagnostics, arguments, null,
                files.getJavaFileObjectsFromFiles(list));
            task.setProcessors(Arrays.asList(new CopyConstructorProcessor()));
            Assertions.assertEquals(succeeds, task.call(), diagnostics.getDiagnostics().toString());
        }
        return diagnostics.getDiagnostics();
    }

    private static boolean hasCopyConstructor(Path classFile) throws Exception {
        return ClassInfo.read(Files.readAllBytes(classFile), BuildBytecode.ASM).hasCopyConstructor();
    }

    private static List<String> messages(List<Diagnostic<? extends JavaFileObject>> diagnostics) {
        return diagnostics.stream().map(diagnostic -> diagnostic.getKind() + " " + diagnostic.getMessage(Locale.ROOT))
            .collect(Collectors.toList());
    }

    @Test
    void masksFileWithByteOrderMarkAndNonAsciiNames(@TempDir Path src, @TempDir Path out, @TempDir Path dir)
        throws Exception {
        source(src, "p/Счёт.java", "package p; public class Счёт { int sum = 1; }");
        Path masks = dir.resolve("masks");
        Files.write(masks, "﻿p.Счёт\n".getBytes(StandardCharsets.UTF_8));

        compile(src, true, "-d", out.toString(), "-A" + CopyConstructorProcessor.TARGETS_FILE + "=" + masks);

        Assertions.assertTrue(hasCopyConstructor(out.resolve("p/Счёт.class")));
    }

    @Test
    void targetsSeparatedBySemicolons(@TempDir Path src, @TempDir Path out) throws Exception {
        source(src, "p/Base.java", "package p; public class Base { int a; }");
        source(src, "p/Sub.java", "package p; public class Sub extends Base { int b; }");

        compile(src, true, "-d", out.toString(), TARGETS + "p.Base;p.Sub");

        Assertions.assertTrue(hasCopyConstructor(out.resolve("p/Base.class")));
        Assertions.assertTrue(hasCopyConstructor(out.resolve("p/Sub.class")));
    }

    @Test
    void invalidMaskIsAnErrorOfTheCompilation(@TempDir Path src, @TempDir Path out) throws Exception {
        source(src, "p/Base.java", "package p; public class Base { int a; }");

        List<String> messages = messages(compile(src, false, "-d", out.toString(), TARGETS + "p.Ba-se"));

        Assertions.assertTrue(messages.stream().anyMatch(m -> m.startsWith("ERROR") && m.contains("p.Ba-se")),
            messages.toString());
        Assertions.assertTrue(messages.stream().noneMatch(m -> m.contains("uncaught exception")), messages.toString());
    }

    @Test
    void classFilesNextToTheSources(@TempDir Path src) throws Exception {
        source(src, "p/Base.java", "package p; public class Base { int a; }");

        List<String> messages = messages(compile(src, true, TARGETS + "p.**"));

        Assertions.assertTrue(hasCopyConstructor(src.resolve("p/Base.class")), messages.toString());
    }

    @Test
    void superclassOnTheModulePath(@TempDir Path lib, @TempDir Path libOut, @TempDir Path app, @TempDir Path appOut)
        throws Exception {
        source(lib, "module-info.java", "module lib { exports lib; }");
        source(lib, "lib/LibBase.java", "package lib; public class LibBase { int a; }");
        compile(lib, true, "-d", libOut.toString(), TARGETS + "lib.**");
        source(app, "module-info.java", "module app { requires lib; }");
        source(app, "app/AppSub.java", "package app; public class AppSub extends lib.LibBase { int b; }");

        List<String> messages = messages(compile(app, true, "-d", appOut.toString(), "--module-path",
            libOut.toString(), TARGETS + "app.**"));

        Assertions.assertTrue(hasCopyConstructor(libOut.resolve("lib/LibBase.class")));
        Assertions.assertTrue(hasCopyConstructor(appOut.resolve("app/AppSub.class")), messages.toString());
    }

}
