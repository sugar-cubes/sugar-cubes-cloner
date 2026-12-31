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
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.sugarcubes.cloner.Cloners;
import io.github.sugarcubes.cloner.Toolsets;
import io.github.sugarcubes.cloner.engine.ReflectionCopierProvider;
import io.github.sugarcubes.cloner.tools.enhancement.CopyConstructorEnhancer.Status;

/**
 * A library whose classes are enhanced, and its users: they need no cloner to compile and to run, unless they clone.
 */
class EnhancedLibraryTest {

    private static final String BASE = "package lib.base; public class Base { private String name = \"n\"; "
        + "public String name() { return name; } }";

    private static final String CHILD = "package lib; public class Child extends lib.base.Base { "
        + "public final int[] own = {1}; }";

    /**
     * As the build tools 2.3.0 wrote it.
     */
    private static final String OLD_BASE = "package lib.base; import io.github.sugarcubes.cloner.CopyContext; "
        + "import io.github.sugarcubes.cloner.generation.CopyConstructors; "
        + "public class Base { private String name = \"n\"; public Base() { } "
        + "protected Base(CopyConstructors marker, Base original, CopyContext context) { "
        + "CopyConstructors.register(context, this); this.name = original.name; } "
        + "public String name() { return name; } }";

    private static final List<String> MASKS = Collections.singletonList("lib.**");

    private Path classes;

    private Path user;

    private final List<String> warnings = new ArrayList<>();

    @BeforeEach
    void directories(@TempDir Path dir) throws Exception {
        classes = Files.createDirectory(dir.resolve("classes"));
        user = Files.createDirectory(dir.resolve("user"));
    }

    /**
     * Compiles the sources, every one in a file of its own.
     */
    private static void compile(Path out, String classpath, List<String> options, String... sources) throws Exception {
        Path src = Files.createTempDirectory(out.getParent(), "src");
        List<File> files = new ArrayList<>();
        for (String source : sources) {
            String name = source.replaceFirst("(?s).*?public class (\\w+).*", "$1");
            files.add(Files.write(src.resolve(name + ".java"), source.getBytes(StandardCharsets.UTF_8)).toFile());
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        List<String> arguments = new ArrayList<>(Arrays.asList("-proc:none", "-d", out.toString(), "-cp", classpath));
        arguments.addAll(options);
        List<String> diagnostics = new ArrayList<>();
        try (StandardJavaFileManager manager = compiler.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            Assertions.assertTrue(compiler.getTask(null, manager, diagnostic -> diagnostics.add(diagnostic.toString()),
                arguments, null, manager.getJavaFileObjectsFromFiles(files)).call(), diagnostics.toString());
        }
        Assertions.assertEquals(Collections.emptyList(), diagnostics);
    }

    private static String cloner() {
        return Samples.classpath().get(0).getPath();
    }

    private ClassesDirectoryEnhancer.Report enhance(List<String> masks) throws Exception {
        return ClassesDirectoryEnhancer.enhance(classes, Samples.classpath(), masks, warnings::add);
    }

    private URLClassLoader loader(ClassLoader parent) throws Exception {
        return new URLClassLoader(new URL[] {classes.toUri().toURL(), user.toUri().toURL()}, parent);
    }

    /**
     * Clones an object of the class {@code lib.Child}.
     *
     * @return simple name of the class of its copier
     */
    private String cloneChild(ClassLoader loader) throws Exception {
        Object original = loader.loadClass("lib.Child").getConstructor().newInstance();

        Object clone = Cloners.clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertEquals("n", clone.getClass().getMethod("name").invoke(clone));
        Assertions.assertArrayEquals(new int[] {1}, (int[]) clone.getClass().getField("own").get(clone));
        return ReflectionCopierProvider.builder(Toolsets.defaults()).build().getCopier(original).getClass()
            .getSimpleName();
    }

    @Test
    void usersNeedNoCloner() throws Exception {
        compile(classes, "", Collections.emptyList(), BASE, CHILD);
        Assertions.assertEquals(2, enhance(MASKS).count(Status.ENHANCED), warnings.toString());

        // no message at all
        compile(user, classes.toString(), Arrays.asList("-Xlint:all", "-Werror"), "package user; public class User "
            + "extends lib.Child { public static String call() { return new User().name() + new lib.Child().own[0]; } }");
        try (URLClassLoader loader = loader(null)) {
            Assertions.assertEquals("n1", loader.loadClass("user.User").getMethod("call").invoke(null));
            for (String name : Arrays.asList("lib.Child", "lib.base.Base")) {
                Class<?> type = loader.loadClass(name);
                Assertions.assertEquals(2, type.getDeclaredConstructors().length);
                // the methods and the annotations are read too
                Assertions.assertTrue(Stream.of(type.getDeclaredConstructors())
                    .anyMatch(constructor -> constructor.getDeclaredAnnotations().length == 1));
            }
        }
    }

    @Test
    void superclassInAnotherPackage() throws Exception {
        compile(classes, "", Collections.emptyList(), BASE, CHILD);
        enhance(MASKS);

        try (URLClassLoader loader = loader(EnhancedLibraryTest.class.getClassLoader())) {
            Assertions.assertEquals("ConstructorCopier", cloneChild(loader));
        }
        try (Stream<Path> files = Files.walk(classes)) {
            Assertions.assertEquals(Arrays.asList("lib/$CopyConstructor.class", "lib/base/$CopyConstructor.class"),
                files.map(file -> classes.relativize(file).toString().replace(File.separatorChar, '/'))
                    .filter(file -> file.contains("$CopyConstructor")).sorted().collect(Collectors.toList()));
        }
    }

    @Test
    void superclassOfOlderToolsHasNoSubclassesWithCopyConstructors() throws Exception {
        compile(classes, cloner(), Collections.emptyList(), OLD_BASE, CHILD);

        ClassesDirectoryEnhancer.Report report = enhance(MASKS);

        Assertions.assertEquals(1, report.count(Status.ALREADY_ENHANCED), report.toString());
        Assertions.assertEquals(1, report.count(Status.SKIPPED), report.toString());
        Assertions.assertTrue(warnings.get(0).contains("superclass lib.base.Base is written by build tools older than"),
            warnings.toString());
        try (URLClassLoader loader = loader(EnhancedLibraryTest.class.getClassLoader())) {
            Assertions.assertNotEquals("ConstructorCopier", cloneChild(loader));
        }
    }

    /**
     * The library of the superclass is replaced by another version, the subclass is not built again.
     */
    @Test
    void superclassReplacedAfterTheBuild() throws Exception {
        for (String replaced : Arrays.asList(OLD_BASE, BASE)) {
            compile(classes, "", Collections.emptyList(), BASE, CHILD);
            enhance(MASKS);
            compile(classes, cloner(), Collections.emptyList(), replaced);

            try (URLClassLoader loader = loader(EnhancedLibraryTest.class.getClassLoader())) {
                Assertions.assertNotEquals("ConstructorCopier", cloneChild(loader));
            }
        }
    }

}
