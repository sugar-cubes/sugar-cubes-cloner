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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.tools.ToolProvider;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.sugarcubes.cloner.tools.BuildBytecode;
import io.github.sugarcubes.cloner.tools.enhancement.ClassInfo;

/**
 * The processor in one compilation with the processors of other libraries, by javac of the JDK of the tests and of
 * JDK 8. Lombok claims its annotations: javac does not ask the processors after it about classes without others.
 */
class OtherProcessorsTest {

    private static final String LOMBOK = System.getProperty("lombok.jar");

    private static final String TOOLS = System.getProperty("processor.classpath");

    private static final String TARGETS = "-A" + CopyConstructorProcessor.TARGETS + "=p.**";

    @TempDir
    private Path src;

    @TempDir
    private Path out;

    private void source(String name, String text) throws Exception {
        Path file = src.resolve(name);
        Files.createDirectories(file.getParent());
        Files.write(file, text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Compiles the sources, returns what javac prints.
     */
    private String javac(boolean jdk8, List<String> options, String... sources) throws Exception {
        List<String> arguments = new ArrayList<>(options);
        arguments.addAll(Arrays.asList("-d", out.toString()));
        Stream.of(sources).map(source -> src.resolve(source).toString()).forEach(arguments::add);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        int code;
        if (jdk8) {
            arguments.add(0, Paths.get(System.getProperty("cloner.jdk8"), "bin", "javac").toString());
            Process process = new ProcessBuilder(arguments).redirectErrorStream(true).start();
            try (InputStream in = process.getInputStream()) {
                in.transferTo(output);
            }
            code = process.waitFor();
        }
        else {
            code = ToolProvider.getSystemJavaCompiler().run(null, output, output, arguments.toArray(new String[0]));
        }
        String text = new String(output.toByteArray(), StandardCharsets.UTF_8);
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

}
