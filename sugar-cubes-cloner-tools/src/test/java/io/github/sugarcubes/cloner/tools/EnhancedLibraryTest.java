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
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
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

    private static final String CLONER_PATH = "io/github/sugarcubes/cloner/";

    private static final String SHADED_PATH = "shaded/cloner/";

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

    /**
     * Compiles and enhances the classes of the user of the library.
     */
    private void enhanceUser(String... sources) throws Exception {
        compile(user, classes.toString(), Collections.emptyList(), sources);
        List<File> classpath = Arrays.asList(new File(cloner()), classes.toFile());
        Assertions.assertEquals(sources.length, ClassesDirectoryEnhancer.enhance(user, classpath, MASKS, warnings::add)
            .count(Status.ENHANCED), warnings.toString());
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

        assertClone(original, Cloners.clone(original));
        return ReflectionCopierProvider.builder(Toolsets.defaults()).build().getCopier(original).getClass()
            .getSimpleName();
    }

    private static void assertClone(Object original, Object clone) throws Exception {
        Assertions.assertNotSame(original, clone);
        Assertions.assertSame(original.getClass(), clone.getClass());
        Assertions.assertEquals("n", clone.getClass().getMethod("name").invoke(clone));
        Assertions.assertArrayEquals(new int[] {1}, (int[]) clone.getClass().getField("own").get(clone));
    }

    /**
     * Renames the package of the cloner in a jar or in a directory of classes, as the tools which shade libraries do.
     */
    private static Path shade(Path from, Path to) throws Exception {
        try (FileSystem jar = Files.isDirectory(from) ? null : FileSystems.newFileSystem(from, (ClassLoader) null);
            Stream<Path> walk = Files.walk(jar == null ? from : jar.getPath("/"))) {
            Path root = jar == null ? from : jar.getPath("/");
            for (Path file : walk.filter(Files::isRegularFile).collect(Collectors.toList())) {
                String name = root.relativize(file).toString().replace(File.separatorChar, '/');
                Path target = to.resolve(name.replace(CLONER_PATH, SHADED_PATH));
                byte[] bytes = Files.readAllBytes(file);
                if (name.endsWith(".class")) {
                    bytes = ClonerLoader.relocate(ClonerLoader.relocate(bytes, CLONER_PATH, SHADED_PATH),
                        CLONER_PATH.replace('/', '.'), SHADED_PATH.replace('/', '.'));
                }
                Files.createDirectories(target.getParent());
                Files.write(target, bytes);
            }
        }
        return to;
    }

    /**
     * Clones an object of the class {@code lib.Child} by the shaded cloner.
     *
     * @return simple name of the class of its copier
     */
    private static String cloneChildByShaded(URL... classpath) throws Exception {
        try (URLClassLoader loader = new URLClassLoader(classpath, ClassLoader.getSystemClassLoader().getParent())) {
            Object original = loader.loadClass("lib.Child").getConstructor().newInstance();
            String shaded = SHADED_PATH.replace('/', '.');
            assertClone(original, loader.loadClass(shaded + "Cloners").getMethod("clone", Object.class)
                .invoke(null, original));
            Class<?> toolset = loader.loadClass(shaded + "Toolset");
            Object builder = loader.loadClass(shaded + "engine.ReflectionCopierProvider").getMethod("builder", toolset)
                .invoke(null, loader.loadClass(shaded + "Toolsets").getMethod("defaults").invoke(null));
            Object provider = builder.getClass().getMethod("build").invoke(builder);
            return provider.getClass().getMethod("getCopier", Object.class).invoke(provider, original).getClass()
                .getSimpleName();
        }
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

    /**
     * The library of the superclass is built by other tools now, which name the marker after the language of the class;
     * the subclass is not built again.
     */
    @Test
    void superclassEnhancedWithAnotherMarker() throws Exception {
        for (String suffix : Arrays.asList("", "Kotlin")) {
            compile(classes, "", Collections.emptyList(), BASE);
            enhance(MASKS);
            enhanceUser(CHILD);
            // only the constructor of the last build is there
            compile(classes, "", Collections.emptyList(), BASE);
            Assertions.assertEquals(1, ClassesDirectoryEnhancer.enhance(classes, Samples.classpath(), MASKS, suffix,
                warnings::add).count(Status.ENHANCED), warnings.toString());

            try (URLClassLoader loader = loader(EnhancedLibraryTest.class.getClassLoader())) {
                Assertions.assertEquals(suffix.isEmpty(), "ConstructorCopier".equals(cloneChild(loader)), suffix);
            }
        }
    }

    /**
     * The class loader of a subclass has its own marker for the package of the superclass, which another class loader
     * has loaded: the JVM does not let the constructors call each other.
     */
    @Test
    void classLoaderOfTheSubclassHasItsOwnMarker() throws Exception {
        compile(classes, "", Collections.emptyList(), BASE);
        enhance(MASKS);
        enhanceUser(CHILD, "package lib.base; public class Other { }");
        Assertions.assertTrue(Files.exists(user.resolve("lib/base/$CopyConstructor.class")));

        ClassLoader cloners = EnhancedLibraryTest.class.getClassLoader();
        try (URLClassLoader parent = new URLClassLoader(new URL[] {classes.toUri().toURL()}, cloners);
            URLClassLoader parentFirst = new URLClassLoader(new URL[] {user.toUri().toURL()}, parent);
            URLClassLoader childFirst = new ChildFirstLoader(user, parent, cloners)) {
            Assertions.assertEquals("ConstructorCopier", cloneChild(parentFirst));
            Assertions.assertNotEquals("ConstructorCopier", cloneChild(childFirst));
        }
    }

    /**
     * An application clones objects of a class loader above its own one, e.g. of a servlet container, which has another
     * copy of the cloner or none: the copy constructors cannot call the cloner of the application.
     */
    @Test
    void classLoaderOfTheLibraryDoesNotSeeTheClonerWhichCopies() throws Exception {
        compile(classes, "", Collections.emptyList(), BASE, CHILD);
        enhance(MASKS);

        ClassLoader platform = ClassLoader.getSystemClassLoader().getParent();
        try (URLClassLoader withoutCloner = loader(platform);
            URLClassLoader withAnother = new URLClassLoader(new URL[] {classes.toUri().toURL(),
                Samples.classpath().get(0).toURI().toURL()}, platform)) {
            Assertions.assertNotEquals("ConstructorCopier", cloneChild(withoutCloner));
            Assertions.assertNotEquals("ConstructorCopier", cloneChild(withAnother));
        }
    }

    /**
     * Only the superclass comes from a class loader which sees another copy of the cloner.
     */
    @Test
    void classLoaderOfTheSuperclassSeesAnotherCloner() throws Exception {
        compile(classes, "", Collections.emptyList(), BASE);
        enhance(MASKS);
        enhanceUser(CHILD);

        try (URLClassLoader parent = new URLClassLoader(new URL[] {classes.toUri().toURL(),
            Samples.classpath().get(0).toURI().toURL()}, ClassLoader.getSystemClassLoader().getParent());
            URLClassLoader child = new ChildFirstLoader(user, parent, Cloners.class.getClassLoader())) {
            Assertions.assertNotEquals("ConstructorCopier", cloneChild(child));
        }
    }

    /**
     * A library carries the cloner under another name: it clones objects of classes enhanced for the ordinary cloner,
     * which the application has or has not, and those of its own classes, shaded together with the cloner.
     */
    @Test
    void shadedCloner(@TempDir Path dir) throws Exception {
        compile(classes, "", Collections.emptyList(), BASE, CHILD);
        enhance(MASKS);
        URL ordinary = Samples.classpath().get(0).toURI().toURL();
        URL shaded = shade(Samples.classpath().get(0).toPath(), dir.resolve("cloner")).toUri().toURL();
        URL application = classes.toUri().toURL();

        Assertions.assertNotEquals("ConstructorCopier", cloneChildByShaded(application, shaded, ordinary));
        Assertions.assertNotEquals("ConstructorCopier", cloneChildByShaded(application, shaded));
        Assertions.assertEquals("ConstructorCopier",
            cloneChildByShaded(shade(classes, dir.resolve("library")).toUri().toURL(), shaded));
    }

    /**
     * Loads the classes of its directory itself, the others by the given class loaders: those of the cloner by the
     * second one, as an application with its own copy of the cloner does.
     */
    private static final class ChildFirstLoader extends URLClassLoader {

        private final ClassLoader cloners;

        ChildFirstLoader(Path classes, ClassLoader parent, ClassLoader cloners) throws Exception {
            super(new URL[] {classes.toUri().toURL()}, parent);
            this.cloners = cloners;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.startsWith(CLONER_PATH.replace('/', '.'))) {
                return cloners.loadClass(name);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null && findResource(name.replace('.', '/') + ".class") != null) {
                    loaded = findClass(name);
                }
                return loaded != null ? loaded : super.loadClass(name, resolve);
            }
        }

    }

}
