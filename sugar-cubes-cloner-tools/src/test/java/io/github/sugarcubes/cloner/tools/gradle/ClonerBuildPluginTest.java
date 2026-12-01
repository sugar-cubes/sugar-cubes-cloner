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
package io.github.sugarcubes.cloner.tools.gradle;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.gradle.util.GradleVersion;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.sugarcubes.cloner.generation.GenerationTargets;
import io.github.sugarcubes.cloner.tools.ClassInfo;
import io.github.sugarcubes.cloner.tools.SamplesAccess;

class ClonerBuildPluginTest {

    /**
     * Gradle running the build; the plugin is compiled against the API of Gradle 8 and is tested in both.
     */
    private static final String CURRENT = "current";

    @ParameterizedTest
    @ValueSource(strings = {"8.11.1", CURRENT})
    void pluginEnhancesClasses(String gradleVersion, @TempDir Path project) throws Exception {
        setUp(project, "");

        BuildResult result = build(project, gradleVersion);

        Path classes = project.resolve("build/classes/java/main");
        SamplesAccess.assertEnhanced(classes);
        Assertions.assertTrue(result.getOutput().contains("Copy constructors: 5 enhanced, 0 already enhanced, 2 skipped"),
            result.getOutput());
    }

    @ParameterizedTest
    @ValueSource(strings = {"8.11.1", CURRENT})
    void processorEnhancesClassesBeforePlugin(String gradleVersion, @TempDir Path project) throws Exception {
        String processorPath = Stream.of(System.getProperty("processor.classpath").split(File.pathSeparator))
            .map(path -> "'" + path.replace('\\', '/') + "'")
            .collect(Collectors.joining(", "));
        setUp(project, "dependencies {\n    annotationProcessor files(" + processorPath + ")\n}\n");

        BuildResult result = build(project, gradleVersion);

        SamplesAccess.assertEnhanced(project.resolve("build/classes/java/main"));
        Assertions.assertTrue(result.getOutput().contains("Copy constructors: 0 enhanced, 5 already enhanced, 2 skipped"),
            result.getOutput());
        Assertions.assertTrue(result.getOutput().contains("[sugar-cubes-cloner] no copy constructor"),
            result.getOutput());
    }

    /**
     * The oldest Kotlin Gradle plugin which works in Gradle 9 is tested in the oldest supported Gradle, the newest in the
     * current one.
     */
    @ParameterizedTest
    @CsvSource({"8.11.1, 1.9.25", CURRENT + ", 2.4.21"})
    void pluginEnhancesKotlinClasses(String gradleVersion, String kotlinVersion, @TempDir Path project)
        throws Exception {
        write(project.resolve("settings.gradle"), "rootProject.name = 'demo'\n");
        write(project.resolve("build.gradle"), "plugins {\n    id 'java'\n"
            + "    id 'org.jetbrains.kotlin.jvm' version '" + kotlinVersion + "'\n    id 'io.github.sugar-cubes.cloner'\n}\n"
            + "repositories {\n    mavenCentral()\n}\n");
        Path kotlin = Files.createDirectories(project.resolve("src/main/kotlin/demo"));
        write(kotlin.resolve("Model.kt"), String.join("\n",
            "package demo",
            "data class Address(val city: String)",
            "open class Base(val id: Long)",
            "class Order(id: Long, val address: Address) : Base(id) {",
            "    val count = { address.city.length }",
            "    companion object { val DEFAULT = Order(0, Address(\"\")) }",
            "}",
            "object Settings { var level = 1 }",
            "fun main() {}",
            ""));
        Path java = Files.createDirectories(project.resolve("src/main/java/demo"));
        write(java.resolve("JavaOrder.java"), "package demo;\n\npublic class JavaOrder extends Base {\n"
            + "    public JavaOrder() {\n        super(1);\n    }\n}\n");
        Path masks = project.resolve("src/main/resources/" + GenerationTargets.RESOURCE);
        Files.createDirectories(masks.getParent());
        write(masks, "demo.**\n");

        BuildResult result = GradleRunner.create()
            .withProjectDir(project.toFile())
            .withPluginClasspath(pluginClasspath())
            .withArguments("classes", "--info", "--stacktrace")
            .withGradleVersion(CURRENT.equals(gradleVersion) ? GradleVersion.current().getVersion() : gradleVersion)
            .build();

        Path kotlinClasses = project.resolve("build/classes/kotlin/main/demo");
        for (String enhanced : new String[] {"Address", "Base", "Order"}) {
            Assertions.assertTrue(hasCopyConstructor(kotlinClasses, enhanced), enhanced);
        }
        // a singleton, a companion object and the file facade are never copied
        for (String ignored : new String[] {"Settings", "Order$Companion", "ModelKt"}) {
            Assertions.assertFalse(hasCopyConstructor(kotlinClasses, ignored), ignored);
        }
        // Java after Kotlin: the superclass in Kotlin already has its copy constructor
        Assertions.assertTrue(hasCopyConstructor(project.resolve("build/classes/java/main/demo"), "JavaOrder"),
            result.getOutput());
        Assertions.assertTrue(result.getOutput().contains("Copy constructors: 3 enhanced, 0 already enhanced, 0 skipped"),
            result.getOutput());
        Assertions.assertTrue(result.getOutput().contains("Copy constructors: 1 enhanced, 0 already enhanced, 0 skipped"),
            result.getOutput());
    }

    /**
     * A compile task of another language with {@code getDestinationDir()} only, as in the Kotlin Gradle plugin before
     * 1.7: the classes are copied from a directory.
     */
    @Test
    void olderCompileTaskWithDestinationDir(@TempDir Path project) throws Exception {
        setUpOtherCompileTask(project, "abstract class OldCompile extends DefaultTask {\n"
            + "    @OutputDirectory File destinationDir\n"
            + "    @TaskAction void compile() {\n"
            + "        project.copy { from 'prebuilt'; into destinationDir }\n"
            + "    }\n"
            + "}\n"
            + "tasks.register('compileKotlin', OldCompile) {\n"
            + "    destinationDir = file('build/classes/old/main')\n"
            + "}\n");

        BuildResult result = buildTask(project, "compileKotlin");

        SamplesAccess.assertEnhanced(project.resolve("build/classes/old/main"));
        Assertions.assertTrue(result.getOutput().contains("Copy constructors: 5 enhanced"), result.getOutput());
    }

    @Test
    void compileTaskWithoutDestinationIsSkipped(@TempDir Path project) throws Exception {
        setUpOtherCompileTask(project, "tasks.register('compileKotlin')\n");

        BuildResult result = buildTask(project, "compileKotlin");

        Assertions.assertTrue(result.getOutput().contains("Copy constructors: cannot find the classes compiled by "
            + ":compileKotlin"), result.getOutput());
    }

    private static void setUpOtherCompileTask(Path project, String task) throws Exception {
        write(project.resolve("settings.gradle"), "rootProject.name = 'demo'\n");
        write(project.resolve("build.gradle"), "plugins {\n    id 'java'\n    id 'io.github.sugar-cubes.cloner'\n}\n"
            + task);
        SamplesAccess.copyClasses(project.resolve("prebuilt"));
        SamplesAccess.writeMasks(project.resolve("src/main/resources"));
    }

    private static BuildResult buildTask(Path project, String task) {
        return GradleRunner.create()
            .withProjectDir(project.toFile())
            .withPluginClasspath(pluginClasspath())
            .withArguments(task, "--info", "--stacktrace")
            .build();
    }

    private static boolean hasCopyConstructor(Path classes, String name) throws IOException {
        return ClassInfo.read(Files.readAllBytes(classes.resolve(name + ".class"))).hasCopyConstructor();
    }

    private static List<File> pluginClasspath() {
        return Stream.of(System.getProperty("processor.classpath").split(File.pathSeparator))
            .map(File::new)
            .collect(Collectors.toList());
    }

    private static void setUp(Path project, String dependencies) throws Exception {
        write(project.resolve("settings.gradle"), "rootProject.name = 'demo'\n");
        write(project.resolve("build.gradle"), "plugins {\n    id 'java'\n    id 'io.github.sugar-cubes.cloner'\n}\n"
            + dependencies);
        Path sources = Files.createDirectories(project.resolve("src/main/java/io/github/sugarcubes/cloner/tools/samples"));
        try (Stream<Path> files = Files.list(SamplesAccess.sources())) {
            for (Path file : (Iterable<Path>) files::iterator) {
                Files.copy(file, sources.resolve(file.getFileName().toString()));
            }
        }
        SamplesAccess.writeMasks(project.resolve("src/main/resources"));
    }

    private static BuildResult build(Path project, String gradleVersion) {
        GradleRunner runner = GradleRunner.create()
            .withProjectDir(project.toFile())
            .withPluginClasspath(pluginClasspath())
            .withArguments("compileJava", "--info", "--stacktrace");
        if (!CURRENT.equals(gradleVersion)) {
            runner.withGradleVersion(gradleVersion);
        }
        return runner.build();
    }

    private static void write(Path file, String content) throws IOException {
        Files.write(file, content.getBytes(StandardCharsets.UTF_8));
    }

}
