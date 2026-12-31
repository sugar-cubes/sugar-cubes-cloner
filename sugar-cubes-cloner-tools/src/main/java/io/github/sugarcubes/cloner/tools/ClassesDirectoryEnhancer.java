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
import java.io.UncheckedIOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import io.github.sugarcubes.cloner.tools.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.tools.enhancement.ClassFiles;
import io.github.sugarcubes.cloner.tools.enhancement.ClassHierarchy;
import io.github.sugarcubes.cloner.tools.enhancement.ClassInfo;
import io.github.sugarcubes.cloner.tools.enhancement.ClassMasks;
import io.github.sugarcubes.cloner.tools.enhancement.CopyConstructorEnhancer;


/**
 * Adds copy constructors to the classes of a directory after compilation: the common part of the Maven and Gradle
 * plugins. The masks are read from {@value ClassMasks#RESOURCE} in the directory or given explicitly; other
 * classes of the classpath are read to check superclasses.
 *
 * @author Maxim Butov
 */
public final class ClassesDirectoryEnhancer {

    private static final String CLASS_SUFFIX = ".class";

    private ClassesDirectoryEnhancer() {
    }

    /**
     * Counts of the results.
     */
    public static final class Report {

        private final Map<CopyConstructorEnhancer.Status, Integer> counts = new EnumMap<>(CopyConstructorEnhancer.Status.class);

        private String engine;

        void add(CopyConstructorEnhancer.Status status) {
            counts.merge(status, 1, Integer::sum);
        }

        /**
         * Returns the number of classes with the status.
         *
         * @param status status
         * @return number of classes
         */
        public int count(CopyConstructorEnhancer.Status status) {
            return counts.getOrDefault(status, 0);
        }

        /**
         * Returns the bytecode engine which read the classes.
         *
         * @return {@code ClassFile API}, {@code ASM}, or {@code null} if no class was read
         */
        public String getEngine() {
            return engine;
        }

        @Override
        public String toString() {
            String report = String.format("%d enhanced, %d already enhanced, %d skipped",
                count(CopyConstructorEnhancer.Status.ENHANCED), count(CopyConstructorEnhancer.Status.ALREADY_ENHANCED),
                count(CopyConstructorEnhancer.Status.SKIPPED));
            int unsupported = count(CopyConstructorEnhancer.Status.UNSUPPORTED);
            if (unsupported != 0) {
                report = String.format("%s, %d of unsupported versions", report, unsupported);
            }
            return engine == null ? report : String.format("%s, by %s", report, engine);
        }

    }

    /**
     * Reads the masks of the resource {@value ClassMasks#RESOURCE} in the directories.
     *
     * @param roots directories, e.g. classes or resources of a source set
     * @return masks, empty if there is no resource
     */
    public static List<String> readMasks(Collection<File> roots) {
        List<String> masks = new ArrayList<>();
        for (File root : roots) {
            File file = new File(root, ClassMasks.RESOURCE);
            if (file.isFile()) {
                try {
                    masks.addAll(ClassMasks.parse(file.toURI().toURL()));
                }
                catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        }
        return masks;
    }

    /**
     * Adds copy constructors to the classes of the directory which match the masks.
     *
     * @param classes directory with class files
     * @param classpath classpath of the compilation, to read superclasses
     * @param masks masks of the classes
     * @param warnings receiver of problems of skipped classes
     * @return report
     * @throws IOException if a file cannot be read or written
     * @throws BuildToolsException if the cloner on the classpath is older than the build tools
     */
    public static Report enhance(Path classes, Collection<File> classpath, List<String> masks, Consumer<String> warnings)
        throws IOException {
        return enhance(classes, classpath, masks, "", warnings);
    }

    /**
     * Adds copy constructors to the classes of the directory which match the masks.
     *
     * @param classes directory with class files
     * @param classpath classpath of the compilation, to read superclasses
     * @param masks masks of the classes
     * @param markerSuffix end of the name of the markers which are added to the packages of the classes: directories
     *     which go into one jar must have different ones, Gradle refuses to pack two files of one name
     * @param warnings receiver of problems of skipped classes
     * @return report
     * @throws IOException if a file cannot be read or written
     * @throws BuildToolsException if the cloner on the classpath is older than the build tools
     */
    public static Report enhance(Path classes, Collection<File> classpath, List<String> masks, String markerSuffix,
        Consumer<String> warnings) throws IOException {
        Report report = new Report();
        if (masks.isEmpty() || !Files.isDirectory(classes)) {
            return report;
        }
        List<Path> files;
        try (Stream<Path> walk = Files.walk(classes)) {
            files = walk.filter(file -> file.toString().endsWith(CLASS_SUFFIX) && Files.isRegularFile(file))
                .collect(Collectors.toList());
        }
        Map<String, Path> local = new HashMap<>();
        for (Path file : files) {
            String relative = classes.relativize(file).toString().replace(File.separatorChar, '/');
            local.put(relative.substring(0, relative.length() - CLASS_SUFFIX.length()), file);
        }
        try (URLClassLoader loader = new URLClassLoader(urls(classpath), null);
            BuildBytecode bytecode = BuildBytecode.forClasspath(classpath)) {
            ClonerContract.check(bytecode.getClonerProblem());
            BytecodeBackend backend = bytecode.getBackend();
            ClassMasks targets = ClassMasks.of(masks);
            ClassHierarchy hierarchy = new FilesHierarchy(targets, markerSuffix, local, loader, backend);
            String unsupported = null;
            for (Map.Entry<String, Path> entry : local.entrySet()) {
                String name = entry.getKey().replace('/', '.');
                if (!targets.matches(name)) {
                    // not read: a file of the resources of the project with this suffix need not be a class
                    report.add(CopyConstructorEnhancer.Status.IGNORED);
                    continue;
                }
                CopyConstructorEnhancer.Result result = enhance(entry.getValue(), hierarchy, backend);
                report.add(result.getStatus());
                if (result.getStatus() == CopyConstructorEnhancer.Status.SKIPPED) {
                    warnings.accept(String.format("%s gets no copy constructor: %s", name, result.getProblem()));
                }
                else if (result.getStatus() == CopyConstructorEnhancer.Status.UNSUPPORTED) {
                    unsupported = result.getProblem();
                }
            }
            report.engine = bytecode.getName();
            if (unsupported != null) {
                warnings.accept(String.format("%d classes get no copy constructors: %s; update the build tools of the "
                    + "cloner", report.count(CopyConstructorEnhancer.Status.UNSUPPORTED), unsupported));
            }
        }
        return report;
    }

    /**
     * Adds the copy constructor to the class file if the class can get it.
     */
    private static CopyConstructorEnhancer.Result enhance(Path file, ClassHierarchy hierarchy, BytecodeBackend backend)
        throws IOException {
        CopyConstructorEnhancer.Result result = CopyConstructorEnhancer.enhance(Files.readAllBytes(file), hierarchy,
            backend);
        if (result.getStatus() == CopyConstructorEnhancer.Status.ENHANCED) {
            Files.write(file, result.getBytes());
        }
        // also of a class enhanced before
        MarkerFiles.write(file, result);
        return result;
    }

    private static URL[] urls(Collection<File> classpath) throws MalformedURLException {
        List<URL> urls = new ArrayList<>();
        for (File file : classpath) {
            urls.add(file.toURI().toURL());
        }
        return urls.toArray(new URL[0]);
    }

    /**
     * Classes of the directory and of the classpath; JDK classes are found by the bootstrap class loader.
     */
    private static final class FilesHierarchy extends ClassHierarchy {

        private final String markerSuffix;

        private final Map<String, Path> local;

        private final ClassLoader classpath;

        private final BytecodeBackend backend;

        private final Map<String, ClassInfo> cache = new HashMap<>();

        FilesHierarchy(ClassMasks targets, String markerSuffix, Map<String, Path> local, ClassLoader classpath,
            BytecodeBackend backend) {
            super(targets);
            this.markerSuffix = markerSuffix;
            this.local = Collections.unmodifiableMap(local);
            this.classpath = classpath;
            this.backend = backend;
        }

        @Override
        protected ClassInfo find(String name) {
            if (!cache.containsKey(name)) {
                cache.put(name, read(name));
            }
            return cache.get(name);
        }

        private ClassInfo read(String name) {
            try {
                Path file = local.get(name);
                byte[] bytes;
                if (file != null) {
                    bytes = Files.readAllBytes(file);
                }
                else {
                    URL resource = classpath.getResource(name + CLASS_SUFFIX);
                    if (resource == null) {
                        return null;
                    }
                    try (InputStream in = ClassFiles.open(resource)) {
                        bytes = ClassFiles.readAll(in);
                    }
                }
                return read(bytes, backend);
            }
            catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        @Override
        protected String newMarker(String name) {
            return super.newMarker(name) + markerSuffix;
        }

        @Override
        protected boolean isLocal(String name) {
            return local.containsKey(name);
        }

    }

}
