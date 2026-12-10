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
package io.github.sugarcubes.cloner.tools.maven;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import io.github.sugarcubes.cloner.tools.BuildBytecode;
import io.github.sugarcubes.cloner.tools.enhancement.ClassInfo;
import io.github.sugarcubes.cloner.tools.enhancement.ClassMasks;

/**
 * The goals of the Maven plugin in Maven builds of a sample project, with the cloner and the plugin of the current
 * version from the test repository of the build. Every Maven of the version catalog builds the project: the oldest
 * Maven 3, the latest release and the next major version; all of them on the JDK of the tests, Maven 4 on JDK 17+.
 */
class MavenPluginTest {

    private static final long MAVEN_TIMEOUT_MINUTES = 10;

    private static final String MAIN_CLASSES = "target/classes/demo";

    private static final String TEST_CLASSES = "target/test-classes/demo";

    private static final int MAVEN4_JDK = 17;

    /**
     * Result of a Maven build.
     */
    private static final class MavenResult {

        final int exitCode;

        final String output;

        MavenResult(int exitCode, String output) {
            this.exitCode = exitCode;
            this.output = output;
        }

    }

    @TempDir
    Path project;

    static Stream<String> mavenVersions() {
        return Stream.of(System.getProperty("cloner.mavenVersions").split(","));
    }

    @BeforeEach
    void writeProject() throws IOException {
        String repository = Path.of(System.getProperty("cloner.testRepository")).toUri().toString();
        write("pom.xml", String.join("\n",
            "<project xmlns=\"http://maven.apache.org/POM/4.0.0\">",
            "  <modelVersion>4.0.0</modelVersion>",
            "  <groupId>demo</groupId>",
            "  <artifactId>demo</artifactId>",
            "  <version>1</version>",
            "  <properties>",
            // the compiler plugin of the oldest Maven does not know the release
            "    <maven.compiler.source>1.8</maven.compiler.source>",
            "    <maven.compiler.target>1.8</maven.compiler.target>",
            "    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>",
            "    <cloner.version>" + System.getProperty("cloner.version") + "</cloner.version>",
            "  </properties>",
            "  <repositories>",
            "    <repository><id>test</id><url>" + repository + "</url></repository>",
            "  </repositories>",
            "  <pluginRepositories>",
            "    <pluginRepository><id>test</id><url>" + repository + "</url></pluginRepository>",
            "  </pluginRepositories>",
            "  <dependencies>",
            "    <dependency>",
            "      <groupId>io.github.sugar-cubes</groupId>",
            "      <artifactId>sugar-cubes-cloner</artifactId>",
            "      <version>${cloner.version}</version>",
            "    </dependency>",
            "  </dependencies>",
            "  <build>",
            "    <plugins>",
            "      <plugin>",
            "        <groupId>io.github.sugar-cubes</groupId>",
            "        <artifactId>sugar-cubes-cloner-tools</artifactId>",
            "        <version>${cloner.version}</version>",
            "        <executions>",
            "          <execution>",
            "            <goals>",
            "              <goal>enhance</goal>",
            "              <goal>enhance-test</goal>",
            "            </goals>",
            "          </execution>",
            "        </executions>",
            "      </plugin>",
            "    </plugins>",
            "  </build>",
            "</project>",
            ""));
        write("src/main/java/demo/Base.java", "package demo;\n\npublic class Base {\n"
            + "    private final long id;\n\n    public Base(long id) {\n        this.id = id;\n    }\n}\n");
        write("src/main/java/demo/Order.java", "package demo;\n\nimport java.util.ArrayList;\nimport java.util.List;\n\n"
            + "public class Order extends Base {\n    private final List<String> lines = new ArrayList<>();\n\n"
            + "    public Order(long id) {\n        super(id);\n    }\n}\n");
        write("src/test/java/demo/TestOrder.java", "package demo;\n\npublic class TestOrder extends Order {\n"
            + "    private String note;\n\n    public TestOrder() {\n        super(1);\n    }\n}\n");
        // the oldest Maven reaches Maven Central by HTTP, which Maven Central refuses
        write("settings.xml", "<settings><mirrors><mirror><id>central-https</id><mirrorOf>central</mirrorOf>"
            + "<url>https://repo.maven.apache.org/maven2</url></mirror></mirrors></settings>\n");
        write("src/main/resources/" + ClassMasks.RESOURCE, "demo.**\n");
        write("src/test/resources/" + ClassMasks.RESOURCE, "demo.**\n");
    }

    @ParameterizedTest
    @MethodSource("mavenVersions")
    void goalsEnhanceMainAndTestClasses(String version) throws Exception {
        // the plugin validation of Maven 3.9+ reports problems of the plugin descriptor
        MavenResult result = maven(version, "-Dmaven.plugin.validation=VERBOSE", "process-test-classes");

        Assertions.assertEquals(0, result.exitCode, result.output);
        Assertions.assertTrue(result.output.contains("Copy constructors: 2 enhanced, 0 already enhanced, 0 skipped"),
            result.output);
        Assertions.assertTrue(result.output.contains("Copy constructors: 1 enhanced, 0 already enhanced, 0 skipped"),
            result.output);
        Assertions.assertTrue(hasCopyConstructor(MAIN_CLASSES, "Base"));
        Assertions.assertTrue(hasCopyConstructor(MAIN_CLASSES, "Order"));
        Assertions.assertTrue(hasCopyConstructor(TEST_CLASSES, "TestOrder"));
        for (String line : result.output.split("\n")) {
            Assertions.assertFalse(line.contains("WARN") && line.contains("sugar-cubes-cloner"), line);
        }
    }

    @ParameterizedTest
    @MethodSource("mavenVersions")
    void secondBuildFindsClassesEnhanced(String version) throws Exception {
        maven(version, "process-classes");

        MavenResult result = maven(version, "process-classes");

        Assertions.assertEquals(0, result.exitCode, result.output);
        Assertions.assertTrue(result.output.contains("Copy constructors: 0 enhanced, 2 already enhanced, 0 skipped"),
            result.output);
    }

    @ParameterizedTest
    @MethodSource("mavenVersions")
    void goalsCanBeSkipped(String version) throws Exception {
        MavenResult result = maven(version, "-Dsugarcubes.cloner.skip=true", "process-classes");

        Assertions.assertEquals(0, result.exitCode, result.output);
        Assertions.assertTrue(result.output.contains("Copy constructors are skipped."), result.output);
        Assertions.assertFalse(hasCopyConstructor(MAIN_CLASSES, "Order"));
    }

    private MavenResult maven(String version, String... arguments) throws IOException, InterruptedException {
        Assumptions.assumeTrue(!version.startsWith("4.") || Runtime.version().feature() >= MAVEN4_JDK,
            "Maven 4 runs on JDK 17+");
        Path mavenHome = Path.of(System.getProperty("cloner.mavenDirectory"), "apache-maven-" + version);
        // --no-transfer-progress is unknown to the oldest Maven, -B keeps the log short enough
        List<String> command = new ArrayList<>(Arrays.asList(mavenHome.resolve("bin/mvn").toString(), "-B",
            "-s", "settings.xml", "-Dmaven.repo.local=" + System.getProperty("cloner.mavenLocalRepository")));
        command.addAll(Arrays.asList(arguments));
        ProcessBuilder builder = new ProcessBuilder(command).directory(project.toFile()).redirectErrorStream(true);
        // Maven runs on the JDK of the tests
        builder.environment().put("JAVA_HOME", System.getProperty("java.home"));
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!process.waitFor(MAVEN_TIMEOUT_MINUTES, TimeUnit.MINUTES)) {
            process.destroyForcibly();
            Assertions.fail("Maven has not finished in " + MAVEN_TIMEOUT_MINUTES + " minutes:\n" + output);
        }
        return new MavenResult(process.exitValue(), output);
    }

    private boolean hasCopyConstructor(String directory, String name) throws IOException {
        return ClassInfo.read(Files.readAllBytes(project.resolve(directory).resolve(name + ".class")), BuildBytecode.ASM)
            .hasCopyConstructor();
    }

    private void write(String path, String content) throws IOException {
        Path file = project.resolve(path);
        Files.createDirectories(file.getParent());
        Files.write(file, content.getBytes(StandardCharsets.UTF_8));
    }

}
