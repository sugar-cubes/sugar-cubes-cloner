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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.io.ObjectStreamClass;
import java.io.StringWriter;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.ElementFilter;
import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.sugarcubes.cloner.tools.BuildBytecode;
import io.github.sugarcubes.cloner.tools.enhancement.ClassInfo;
import io.github.sugarcubes.cloner.tools.enhancement.ClassMasks;

/**
 * The processor in one compilation with the processors of other libraries, by javac of the JDK of the tests and of
 * JDK 8. Lombok claims its annotations: javac does not ask the processors after it about classes without others.
 */
class OtherProcessorsTest {

    private static final String LOMBOK = System.getProperty("lombok.jar");

    private static final String TOOLS = System.getProperty("processor.classpath");

    private static final String GENERATOR = "gen.Generator";

    private static final String TARGETS = "-A" + CopyConstructorProcessor.TARGETS + "=p.**";

    @TempDir
    private Path src;

    @TempDir
    private Path out;

    @TempDir
    private Path generator;

    private void source(String name, String text) throws Exception {
        Path file = src.resolve(name);
        Files.createDirectories(file.getParent());
        Files.write(file, text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Compiles the sources, returns what javac prints.
     */
    private String javac(boolean jdk8, List<String> options, String... sources) throws Exception {
        return javac(jdk8, out, options, sources);
    }

    private String javac(boolean jdk8, Path output, List<String> options, String... sources) throws Exception {
        List<String> arguments = new ArrayList<>(options);
        arguments.addAll(Arrays.asList("-d", output.toString()));
        Stream.of(sources).map(source -> src.resolve(source).toString()).forEach(arguments::add);
        ByteArrayOutputStream printed = new ByteArrayOutputStream();
        int code;
        if (jdk8) {
            arguments.add(0, Paths.get(System.getProperty("cloner.jdk8"), "bin", "javac").toString());
            Process process = new ProcessBuilder(arguments).redirectErrorStream(true).start();
            try (InputStream in = process.getInputStream()) {
                in.transferTo(printed);
            }
            code = process.waitFor();
        }
        else {
            code = ToolProvider.getSystemJavaCompiler().run(null, printed, printed, arguments.toArray(new String[0]));
        }
        String text = new String(printed.toByteArray(), StandardCharsets.UTF_8);
        Assertions.assertEquals(0, code, text);
        return text;
    }

    private static List<String> withLombok(boolean lombokFirst, String... more) {
        List<String> options = new ArrayList<>(Arrays.asList("-processorpath",
            lombokFirst ? LOMBOK + File.pathSeparator + TOOLS : TOOLS + File.pathSeparator + LOMBOK, TARGETS));
        options.addAll(Arrays.asList(more));
        return options;
    }

    private boolean hasCopyConstructor(String name) throws Exception {
        return ClassInfo.read(Files.readAllBytes(out.resolve(name)), BuildBytecode.ASM).hasCopyConstructor();
    }

    private void lombokSources() throws Exception {
        source("p/Base.java", "package p; @lombok.Data public class Base { int a; static class Nested { int n; } }");
        source("p/Sub.java", "package p; @lombok.Data @lombok.Builder @lombok.EqualsAndHashCode(callSuper = true) "
            + "public class Sub extends Base { String b; Object local() { class Local { } return new Local(); } }");
    }

    @ParameterizedTest
    @CsvSource({"false, false", "false, true", "true, false", "true, true"})
    void lombok(boolean jdk8, boolean lombokFirst) throws Exception {
        lombokSources();

        // the subclass first: the superclass is known before its class file is written
        String output = javac(jdk8, withLombok(lombokFirst, "-cp", LOMBOK), "p/Sub.java", "p/Base.java");

        for (String name : Arrays.asList("Base", "Base$Nested", "Sub", "Sub$SubBuilder")) {
            Assertions.assertTrue(hasCopyConstructor("p/" + name + ".class"), name + ": " + output);
        }
        Assertions.assertFalse(hasCopyConstructor("p/Sub$1Local.class"));
        Assertions.assertFalse(output.contains("[sugar-cubes-cloner]"), output);
    }

    /**
     * An incremental compilation: the superclass is a class file with a copy constructor.
     */
    @ParameterizedTest
    @CsvSource({"false, false", "false, true", "true, false", "true, true"})
    void oneSourceCompiledAgain(boolean jdk8, boolean lombokFirst) throws Exception {
        lombokSources();
        String classpath = LOMBOK + File.pathSeparator + out;
        javac(jdk8, withLombok(lombokFirst, "-cp", LOMBOK), "p/Sub.java", "p/Base.java");
        byte[] base = Files.readAllBytes(out.resolve("p/Base.class"));
        Files.delete(out.resolve("p/Sub.class"));

        String output = javac(jdk8, withLombok(lombokFirst, "-cp", classpath), "p/Sub.java");

        Assertions.assertTrue(hasCopyConstructor("p/Sub.class"), output);
        Assertions.assertArrayEquals(base, Files.readAllBytes(out.resolve("p/Base.class")));
    }

    @ParameterizedTest
    @CsvSource({"false, false, true", "false, true, true", "true, false, true", "true, true, true",
        "false, true, false", "true, true, false"})
    void problemIsReportedOnceAtTheSource(boolean jdk8, boolean lombokFirst, boolean enhance) throws Exception {
        source("p/Bad.java", "package p; @lombok.Data @lombok.EqualsAndHashCode(callSuper = false) "
            + "public class Bad extends java.util.ArrayList<String> { int a; }");

        String output = javac(jdk8, withLombok(lombokFirst, "-cp", LOMBOK,
            "-A" + CopyConstructorProcessor.ENHANCE + "=" + enhance), "p/Bad.java");

        List<String> warnings = Stream.of(output.split("\\R")).filter(line -> line.contains("[sugar-cubes-cloner]"))
            .collect(Collectors.toList());
        Assertions.assertEquals(1, warnings.size(), output);
        Assertions.assertTrue(warnings.get(0).contains("Bad.java:1: ")
            && warnings.get(0).contains("superclass java.util.ArrayList has no copy constructor"), output);
        Assertions.assertFalse(hasCopyConstructor("p/Bad.class"));
    }

    /**
     * Compiles a processor which generates a superclass and an interface, both serializable, in the first
     * round.
     */
    private void compileGenerator(boolean jdk8) throws Exception {
        source("gen/Generator.java", String.join("\n",
            "package gen;",
            "@javax.annotation.processing.SupportedAnnotationTypes(\"*\")",
            "public class Generator extends javax.annotation.processing.AbstractProcessor {",
            "    private boolean done;",
            "    public javax.lang.model.SourceVersion getSupportedSourceVersion() {",
            "        return javax.lang.model.SourceVersion.latest();",
            "    }",
            "    public boolean process(java.util.Set<? extends javax.lang.model.element.TypeElement> annotations,",
            "        javax.annotation.processing.RoundEnvironment round) {",
            "        if (!done) {",
            "            done = true;",
            "            write(\"GenBase\", \"public class GenBase implements java.io.Serializable { int g; }\");",
            "            write(\"GenInterface\", \"public interface GenInterface extends java.io.Serializable { }\");",
            "        }",
            "        return false;",
            "    }",
            "    private void write(String name, String text) {",
            "        try (java.io.Writer out = processingEnv.getFiler().createSourceFile(\"p.\" + name).openWriter()) {",
            "            out.write(\"package p; \" + text);",
            "        }",
            "        catch (java.io.IOException e) {",
            "            throw new IllegalStateException(e);",
            "        }",
            "    }",
            "}"));
        javac(jdk8, generator, Arrays.asList("-proc:none"), "gen/Generator.java");
    }

    /**
     * Compiles the sources with the generator and maybe with the processor.
     */
    private String withGenerator(boolean jdk8, String processors, String... sources) throws Exception {
        List<String> options = new ArrayList<>(Arrays.asList("-processorpath", generator + File.pathSeparator + TOOLS,
            "-processor", processors, TARGETS));
        return javac(jdk8, options, sources);
    }

    private long serialVersion(String name) throws Exception {
        try (URLClassLoader loader = new URLClassLoader(new URL[] {out.toUri().toURL()}, null)) {
            return ObjectStreamClass.lookup(loader.loadClass(name)).getSerialVersionUID();
        }
    }

    private boolean hasSerialVersionField(String name) throws Exception {
        return ClassInfo.read(Files.readAllBytes(out.resolve(name)), BuildBytecode.ASM).getSerialVersion()
            != ClassInfo.SerialVersion.COMPUTED;
    }

    /**
     * The elements of the first round do not know the generated supertypes, on JDK 8 they never do.
     */
    @ParameterizedTest
    @CsvSource({"false, false", "false, true", "true, false", "true, true"})
    void generatedSupertypes(boolean jdk8, boolean generatorFirst) throws Exception {
        compileGenerator(jdk8);
        source("p/A.java", "package p; public class A extends GenBase { int a; }");
        source("p/B.java", "package p; public class B implements GenInterface { int b; }");
        source("p/Plain.java", "package p; public class Plain implements Runnable { int c; public void run() { } }");
        String[] sources = {"p/A.java", "p/B.java", "p/Plain.java"};
        withGenerator(jdk8, GENERATOR, sources);
        long serialVersionA = serialVersion("p.A");
        long serialVersionB = serialVersion("p.B");
        Assertions.assertFalse(hasCopyConstructor("p/A.class"));

        String processor = CopyConstructorProcessor.class.getName();
        String output = withGenerator(jdk8, generatorFirst ? GENERATOR + "," + processor : processor + "," + GENERATOR,
            sources);

        Assertions.assertEquals(serialVersionA, serialVersion("p.A"), output);
        Assertions.assertEquals(serialVersionB, serialVersion("p.B"), output);
        for (String name : Arrays.asList("GenBase", "A", "B", "Plain")) {
            Assertions.assertTrue(hasCopyConstructor("p/" + name + ".class"), name + ": " + output);
        }
        Assertions.assertTrue(hasSerialVersionField("p/A.class"));
        Assertions.assertTrue(hasSerialVersionField("p/B.class"));
        Assertions.assertFalse(hasSerialVersionField("p/Plain.class"));
        Assertions.assertFalse(output.contains("[sugar-cubes-cloner]"), output);
    }

    /**
     * What depends on a supertype which is not resolved is unknown: it may be serializable.
     */
    @Test
    void unresolvedSupertypes() throws Exception {
        source("p/A.java", "package p; class A extends Missing { }");
        source("p/B.java", "package p; class B implements q.Missing<String> { }");
        source("p/C.java", "package p; class C implements Runnable { public void run() { } }");
        Map<String, Boolean> serializable = new HashMap<>();
        Map<String, Optional<String>> problems = new HashMap<>();
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        StandardJavaFileManager files = compiler.getStandardFileManager(null, null, null);
        JavaCompiler.CompilationTask task = compiler.getTask(new StringWriter(), files, null,
            Arrays.asList("-proc:only"), null, files.getJavaFileObjects(src.resolve("p/A.java").toFile(),
                src.resolve("p/B.java").toFile(), src.resolve("p/C.java").toFile()));
        task.setProcessors(Collections.singleton(new CopyConstructorProcessor() {
            @Override
            public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment round) {
                ElementsHierarchy hierarchy = new ElementsHierarchy(ClassMasks.of(Arrays.asList("p.**")),
                    processingEnv.getElementUtils(), processingEnv.getFiler(), BuildBytecode.ASM);
                ElementFilter.typesIn(round.getRootElements()).forEach(hierarchy::addLocal);
                for (String name : hierarchy.localNames()) {
                    serializable.put(name, hierarchy.isSerializable(name));
                    problems.put(name, hierarchy.problem(name));
                }
                return false;
            }
        }));
        task.call();

        Map<String, Boolean> expected = new HashMap<>();
        expected.put("p/A", null);
        expected.put("p/B", null);
        expected.put("p/C", false);
        Assertions.assertEquals(expected, serializable);
        Assertions.assertEquals(Optional.of("superclass Missing is not found or its class file cannot be read"),
            problems.get("p/A"));
        Assertions.assertEquals(Optional.empty(), problems.get("p/B"));
    }

}
