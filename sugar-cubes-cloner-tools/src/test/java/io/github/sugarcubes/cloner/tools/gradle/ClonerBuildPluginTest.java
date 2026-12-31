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
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import javax.tools.ToolProvider;

import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.sugarcubes.cloner.tools.BuildBytecode;
import io.github.sugarcubes.cloner.tools.SamplesAccess;
import io.github.sugarcubes.cloner.tools.enhancement.ClassInfo;
import io.github.sugarcubes.cloner.tools.enhancement.ClassMasks;
import io.github.sugarcubes.cloner.tools.enhancement.LoadedCopyConstructors;

class ClonerBuildPluginTest {

    /**
     * Gradle running the build, on the JDK of the tests.
     */
    private static final String CURRENT = "current";

    /**
     * The oldest Gradle which the plugin supports, the one of the API it is compiled against. It and the other old
     * Gradle versions below run on JDK 8; the versions come from the version catalog of the project.
     */
    private static final String OLDEST = version("gradle-api");

    /**
     * The oldest Gradle of the Kotlin Gradle plugin 1.9.
     */
    private static final String OLDEST_KOTLIN1 = version("gradle-kotlin1");

    /**
     * The oldest Gradle whose plugins compile Scala 2.13 and Groovy 4.
     */
    private static final String OLDEST_SCALA_GROOVY = version("gradle-scala-groovy");

    private static final String KOTLIN1 = version("kotlin1");

    private static final String KOTLIN2 = version("kotlin2");

    private static final String SCALA2 = version("scala2");

    private static final String GROOVY4 = version("groovy4");

    private static String version(String alias) {
        return System.getProperty("versions." + alias);
    }

    static Stream<String> scalaGroovyGradleVersions() {
        return Stream.of(OLDEST_SCALA_GROOVY, CURRENT);
    }

    /**
     * The oldest Gradle of the Kotlin Gradle plugin 1.9 with it, the current one with the newest Kotlin Gradle plugin.
     */
    static Stream<Arguments> kotlinVersions() {
        return Stream.of(Arguments.of(OLDEST_KOTLIN1, KOTLIN1), Arguments.of(CURRENT, KOTLIN2));
    }

    /**
     * The samples, among them a record, need JDK 16+, the current Gradle; the oldest one builds Java 8 classes below.
     */
    @Test
    void pluginEnhancesClasses(@TempDir Path project) throws Exception {
        setUp(project, "");

        BuildResult result = gradle(project, CURRENT, "compileJava");

        Path classes = project.resolve("build/classes/java/main");
        SamplesAccess.assertEnhanced(classes);
        Assertions.assertTrue(result.getOutput().contains("Copy constructors: 4 enhanced, 0 already enhanced, 3 skipped"),
            result.getOutput());
    }

    @Test
    void processorEnhancesClassesBeforePlugin(@TempDir Path project) throws Exception {
        setUp(project, "dependencies {\n    annotationProcessor files(" + processorFiles() + ")\n}\n");

        BuildResult result = gradle(project, CURRENT, "compileJava");

        SamplesAccess.assertEnhanced(project.resolve("build/classes/java/main"));
        Assertions.assertTrue(result.getOutput().contains("Copy constructors: 0 enhanced, 4 already enhanced, 3 skipped"),
            result.getOutput());
        Assertions.assertTrue(result.getOutput().contains("[sugar-cubes-cloner] no copy constructor"),
            result.getOutput());
    }

    /**
     * The oldest Gradle which the plugin supports, the one of the API it is compiled against, on JDK 8: a project of
     * Java 8 classes, enhanced by the plugin alone and by the processor and the plugin.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void pluginWorksInOldestGradle(boolean processor, @TempDir Path project) throws Exception {
        write(project.resolve("settings.gradle"), "rootProject.name = 'demo'\n");
        write(project.resolve("build.gradle"), "plugins {\n    id 'java'\n    id 'io.github.sugar-cubes.cloner'\n}\n"
            + "sourceCompatibility = '1.8'\ntargetCompatibility = '1.8'\n"
            + (processor ? "dependencies {\n    annotationProcessor files(" + processorFiles() + ")\n}\n" : ""));
        Path java = Files.createDirectories(project.resolve("src/main/java/demo"));
        write(java.resolve("Base.java"), "package demo;\n\npublic class Base {\n    private final long id;\n\n"
            + "    public Base(long id) {\n        this.id = id;\n    }\n}\n");
        write(java.resolve("Order.java"), "package demo;\n\nimport java.util.ArrayList;\nimport java.util.List;\n\n"
            + "public class Order extends Base {\n    private final List<String> lines = new ArrayList<>();\n\n"
            + "    public Order() {\n        super(1);\n    }\n}\n");
        write(java.resolve("Lines.java"), "package demo;\n\npublic class Lines extends java.util.ArrayList<String> {\n}\n");
        Path masks = project.resolve("src/main/resources/" + ClassMasks.RESOURCE);
        Files.createDirectories(masks.getParent());
        write(masks, "demo.**\n");
        BuildResult result = gradle(project, OLDEST, "classes");

        Path classes = project.resolve("build/classes/java/main/demo");
        Assertions.assertTrue(hasCopyConstructor(classes, "Base"), result.getOutput());
        Assertions.assertTrue(hasCopyConstructor(classes, "Order"), result.getOutput());
        Assertions.assertFalse(hasCopyConstructor(classes, "Lines"), result.getOutput());
        String report = processor ? "Copy constructors: 0 enhanced, 2 already enhanced, 1 skipped"
            : "Copy constructors: 2 enhanced, 0 already enhanced, 1 skipped";
        Assertions.assertTrue(result.getOutput().contains(report), result.getOutput());
    }

    /**
     * The oldest Kotlin Gradle plugin which works in Gradle 9 is tested in its oldest Gradle, the newest in the current
     * Gradle.
     */
    @ParameterizedTest
    @MethodSource("kotlinVersions")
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
        Path masks = project.resolve("src/main/resources/" + ClassMasks.RESOURCE);
        Files.createDirectories(masks.getParent());
        write(masks, "demo.**\n");

        BuildResult result = gradle(project, gradleVersion, "jar");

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
        assertMarkersOfJar(project, "", "Kotlin");
    }

    /**
     * The jar holds the classes of all languages: a package has the markers under names which do not clash.
     */
    private static void assertMarkersOfJar(Path project, String... suffixes) throws IOException {
        try (JarFile jar = new JarFile(project.resolve("build/libs/demo.jar").toFile())) {
            Assertions.assertEquals(
                Stream.of(suffixes).map(suffix -> "demo/$CopyConstructor" + suffix + ".class").collect(Collectors.toList()),
                jar.stream().map(ZipEntry::getName).filter(name -> name.contains("/$CopyConstructor")).sorted()
                    .collect(Collectors.toList()));
        }
        // the agent looks for a copy constructor with each of these markers
        for (String suffix : suffixes) {
            Assertions.assertTrue(LoadedCopyConstructors.possibleDescriptors("demo/Order")
                .containsKey("demo/$CopyConstructor" + suffix), suffix);
        }
    }

    /**
     * Scala and Groovy are compiled after Java: their subclasses of Java classes get copy constructors, singletons of
     * Scala do not.
     */
    @ParameterizedTest
    @MethodSource("scalaGroovyGradleVersions")
    void pluginEnhancesScalaAndGroovyClasses(String gradleVersion, @TempDir Path project) throws Exception {
        write(project.resolve("settings.gradle"), "rootProject.name = 'demo'\n");
        write(project.resolve("build.gradle"), "plugins {\n    id 'scala'\n    id 'groovy'\n"
            + "    id 'io.github.sugar-cubes.cloner'\n}\n"
            + "repositories {\n    mavenCentral()\n}\n"
            + "dependencies {\n    implementation 'org.scala-lang:scala-library:" + SCALA2 + "'\n"
            // no cloner: the copy constructor of the Java superclass, which the Groovy compiler reads, does not need it
            + "    implementation 'org.apache.groovy:groovy:" + GROOVY4 + "'\n}\n");
        Path java = Files.createDirectories(project.resolve("src/main/java/demo"));
        write(java.resolve("Base.java"), "package demo;\n\npublic class Base {\n    private final long id;\n\n"
            + "    public Base(long id) {\n        this.id = id;\n    }\n}\n");
        Path scala = Files.createDirectories(project.resolve("src/main/scala/demo"));
        write(scala.resolve("Model.scala"), String.join("\n",
            "package demo",
            "case class Item(name: String)",
            "class ScalaOrder(id: Long, val items: List[Item]) extends Base(id)",
            "object Registry { var level = 1 }",
            "case object Empty",
            ""));
        Path groovy = Files.createDirectories(project.resolve("src/main/groovy/demo"));
        write(groovy.resolve("GroovyOrder.groovy"), "package demo\n\nclass GroovyOrder extends Base {\n"
            + "    List<String> lines = []\n\n    GroovyOrder() {\n        super(1)\n    }\n}\n");
        Path masks = project.resolve("src/main/resources/" + ClassMasks.RESOURCE);
        Files.createDirectories(masks.getParent());
        write(masks, "demo.**\n");

        BuildResult result = gradle(project, gradleVersion, "jar");

        Assertions.assertTrue(hasCopyConstructor(project.resolve("build/classes/java/main/demo"), "Base"),
            result.getOutput());
        Path scalaClasses = project.resolve("build/classes/scala/main/demo");
        for (String enhanced : new String[] {"Item", "ScalaOrder"}) {
            Assertions.assertTrue(hasCopyConstructor(scalaClasses, enhanced), enhanced);
        }
        // Scala objects, among them the companion object of the case class, are never copied
        for (String ignored : new String[] {"Item$", "Registry$", "Empty$"}) {
            Assertions.assertFalse(hasCopyConstructor(scalaClasses, ignored), ignored);
        }
        Assertions.assertTrue(hasCopyConstructor(project.resolve("build/classes/groovy/main/demo"), "GroovyOrder"),
            result.getOutput());
        Assertions.assertFalse(result.getOutput().contains("gets no copy constructor"), result.getOutput());
        assertMarkersOfJar(project, "", "Groovy", "Scala");
    }

    /**
     * Gradle compiles one changed class again, next to the classes enhanced before and to the marker, which it does not
     * know.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void incrementalCompilation(boolean processor, @TempDir Path project) throws Exception {
        write(project.resolve("settings.gradle"), "rootProject.name = 'demo'\n");
        write(project.resolve("build.gradle"), "plugins {\n    id 'java'\n    id 'io.github.sugar-cubes.cloner'\n}\n"
            + (processor ? "dependencies {\n    annotationProcessor files(" + processorFiles() + ")\n}\n" : ""));
        Path java = Files.createDirectories(project.resolve("src/main/java/demo"));
        write(java.resolve("Base.java"), "package demo;\n\npublic class Base {\n    long id;\n}\n");
        write(java.resolve("Order.java"), "package demo;\n\npublic class Order extends Base {\n    int a;\n}\n");
        Path masks = project.resolve("src/main/resources/" + ClassMasks.RESOURCE);
        Files.createDirectories(masks.getParent());
        write(masks, "demo.**\n");
        Path classes = project.resolve("build/classes/java/main/demo");
        gradle(project, CURRENT, "jar");
        byte[] base = Files.readAllBytes(classes.resolve("Base.class"));

        write(java.resolve("Order.java"), "package demo;\n\npublic class Order extends Base {\n    int b;\n}\n");
        BuildResult result = gradle(project, CURRENT, "jar");

        Assertions.assertTrue(result.getOutput().contains("Incremental compilation of"), result.getOutput());
        Assertions.assertTrue(hasCopyConstructor(classes, "Order"), result.getOutput());
        Assertions.assertArrayEquals(base, Files.readAllBytes(classes.resolve("Base.class")));
        assertMarkersOfJar(project, "");
        Assertions.assertTrue(gradle(project, CURRENT, "jar").getOutput().contains("Task :compileJava UP-TO-DATE"));
    }

    /**
     * Ways to run the processor of the cloner or not: the build script, and whether the masks are passed to it.
     */
    static Stream<Arguments> processors() {
        String others = "    annotationProcessor files('processors')\n";
        String cloners = "    annotationProcessor files(" + processorFiles() + ")\n";
        String options = "tasks.named('compileJava') {\n    options.compilerArgs += ";
        return Stream.of(
            Arguments.of(CURRENT, "", false),
            Arguments.of(CURRENT, "dependencies {\n" + others + "}\n", false),
            Arguments.of(CURRENT, "dependencies {\n" + cloners + "}\n", true),
            Arguments.of(CURRENT, "dependencies {\n" + others + cloners + "}\n", true),
            // on the compile classpath only: Gradle 5+ does not run it
            Arguments.of(CURRENT, "dependencies {\n" + others + "    compileOnly files(" + processorFiles() + ")\n}\n",
                false),
            // the only processor which runs is named, by a GString
            Arguments.of(CURRENT, "dependencies {\n" + others + cloners + "}\ndef other = 'other.OtherProcessor'\n"
                + options + "['-processor', \"${other}\"]\n}\n", false),
            Arguments.of(OLDEST, "dependencies {\n" + others + "}\n", false),
            Arguments.of(OLDEST, "dependencies {\n" + others + cloners + "}\n", true),
            // Gradle 4 runs the processors of the compile classpath
            Arguments.of(OLDEST, "dependencies {\n    compileOnly files('processors')\n}\n", false),
            Arguments.of(OLDEST, "dependencies {\n    compileOnly files(" + processorFiles() + ")\n}\n", true));
    }

    /**
     * {@code javac} warns of an option which no processor knows, an error here: the option of the processor of the
     * cloner is passed only if it runs.
     */
    @ParameterizedTest
    @MethodSource("processors")
    void optionIsPassedToProcessorOfCloner(String gradleVersion, String script, boolean passed, @TempDir Path project)
        throws Exception {
        writeStrictProject(project, script);

        BuildResult result = gradle(project, gradleVersion, "compileJava");

        String report = passed ? "Copy constructors: 0 enhanced, 1 already enhanced, 0 skipped"
            : "Copy constructors: 1 enhanced, 0 already enhanced, 0 skipped";
        // without the masks the processor of the cloner leaves the class to the plugin
        Assertions.assertTrue(result.getOutput().contains(report), result.getOutput());
    }

    /**
     * The processor path is looked at when the task runs, also if the task comes from the configuration cache.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void configurationCache(boolean processor, @TempDir Path project) throws Exception {
        // set after the plugin has configured the task
        writeStrictProject(project, "dependencies {\n    annotationProcessor files('processors')\n}\n"
            + (processor ? "tasks.named('compileJava') {\n    options.annotationProcessorPath = "
                + "files('processors', " + processorFiles() + ")\n}\n" : ""));
        String report = processor ? "Copy constructors: 0 enhanced, 1 already enhanced, 0 skipped"
            : "Copy constructors: 1 enhanced, 0 already enhanced, 0 skipped";

        BuildResult stored = gradle(project, CURRENT, "compileJava", "--configuration-cache");
        write(project.resolve("src/main/java/demo/Order.java"), "package demo;\n\npublic class Order {\n    int b;\n}\n");
        BuildResult reused = gradle(project, CURRENT, "compileJava", "--configuration-cache");

        Assertions.assertTrue(stored.getOutput().contains(report), stored.getOutput());
        Assertions.assertTrue(reused.getOutput().contains("Reusing configuration cache"), reused.getOutput());
        Assertions.assertTrue(reused.getOutput().contains(report), reused.getOutput());
    }

    /**
     * A project compiled with all warnings as errors, and a processor of somebody else in the directory
     * {@code processors}.
     */
    private static void writeStrictProject(Path project, String script) throws Exception {
        write(project.resolve("settings.gradle"), "rootProject.name = 'demo'\n");
        write(project.resolve("build.gradle"), "plugins {\n    id 'java'\n    id 'io.github.sugar-cubes.cloner'\n}\n"
            + "tasks.withType(JavaCompile) {\n    options.compilerArgs += ['-Xlint:all', '-Werror']\n}\n" + script);
        Path java = Files.createDirectories(project.resolve("src/main/java/demo"));
        write(java.resolve("Order.java"), "package demo;\n\npublic class Order {\n    int a;\n}\n");
        Path masks = project.resolve("src/main/resources/" + ClassMasks.RESOURCE);
        Files.createDirectories(masks.getParent());
        write(masks, "demo.**\n");
        Path processors = Files.createDirectories(project.resolve("processors"));
        Path source = project.resolve("OtherProcessor.java");
        write(source, String.join("\n",
            "package other;",
            "import java.util.*;",
            "import javax.annotation.processing.*;",
            "import javax.lang.model.SourceVersion;",
            "import javax.lang.model.element.TypeElement;",
            "public class OtherProcessor extends AbstractProcessor {",
            "    @Override public Set<String> getSupportedAnnotationTypes() { return Collections.singleton(\"*\"); }",
            "    @Override public SourceVersion getSupportedSourceVersion() { return SourceVersion.latest(); }",
            "    @Override public boolean process(Set<? extends TypeElement> types, RoundEnvironment round) {",
            "        return false;",
            "    }",
            "}",
            ""));
        // the oldest Gradle runs it on JDK 8
        Assertions.assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, "--release", "8",
            "-Xlint:-options", "-proc:none", "-d", processors.toString(), source.toString()));
        Path services = processors.resolve("META-INF/services/javax.annotation.processing.Processor");
        Files.createDirectories(services.getParent());
        write(services, "# somebody else\nother.OtherProcessor\n");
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
        Assertions.assertTrue(result.getOutput().contains("Copy constructors: 4 enhanced"), result.getOutput());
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

    private static BuildResult buildTask(Path project, String task) throws IOException {
        return gradle(project, CURRENT, task);
    }

    private static boolean hasCopyConstructor(Path classes, String name) throws IOException {
        return ClassInfo.read(Files.readAllBytes(classes.resolve(name + ".class")), BuildBytecode.ASM).hasCopyConstructor();
    }

    /**
     * The build tools and ASM, as file paths for {@code files(...)} of a build script.
     */
    private static String processorFiles() {
        return pluginClasspath().stream()
            .map(file -> "'" + file.getPath().replace('\\', '/') + "'")
            .collect(Collectors.joining(", "));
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

    /**
     * Runs the tasks in the Gradle version: the current one on the JDK of the tests, the old ones on JDK 8.
     */
    private static BuildResult gradle(Path project, String gradleVersion, String... tasks) throws IOException {
        GradleRunner runner = GradleRunner.create()
            .withProjectDir(project.toFile())
            .withPluginClasspath(pluginClasspath())
            .withArguments(Stream.concat(Stream.of(tasks), Stream.of("--info", "--stacktrace"))
                .collect(Collectors.toList()));
        if (!CURRENT.equals(gradleVersion)) {
            write(project.resolve("gradle.properties"), "org.gradle.java.home="
                + System.getProperty("cloner.jdk8").replace('\\', '/') + "\n");
            runner.withGradleVersion(gradleVersion);
        }
        return runner.build();
    }

    private static void write(Path file, String content) throws IOException {
        Files.write(file, content.getBytes(StandardCharsets.UTF_8));
    }

}
