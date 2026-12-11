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
package com.acme.sweeps;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * Runs the sweeps and the stress test and reads their reports: a line {@code DIFF} tells that a clone behaves in
 * another way than its original, a line {@code CLONEFAIL} that the cloner has refused an object.
 */
class SweepsTest {

    /**
     * What the cloner refuses with the default toolset, by the documentation: collections on references, iterators
     * of the collections which are rebuilt, documents of Swing, tasks.
     */
    private static final Set<String> REFUSED = Set.of(
        "WeakHashMap", "newSetFromMap(WeakHashMap)", "MyWeakHashMap",
        "iterator LinkedList", "listIterator LinkedList", "iterator ArrayDeque", "descendingIterator ArrayDeque",
        "iterator LinkedHashSet", "iterator LinkedHashMap.keySet", "iterator alone HashMap single",
        "Enumeration Hashtable",
        "swing PlainDocument", "swing DefaultStyledDocument",
        "ForkJoinTask unforked");

    /**
     * Known differences on OpenJ9: its cryptography keeps the state of a digest, a MAC, a cipher or a signature in
     * native memory, which a copy by fields does not copy; its stack walker is not a constant of its class.
     */
    private static final Set<String> KNOWN_ON_OPENJ9 = Set.of(
        "MessageDigest", "MessageDigest MD5/SHA-1/SHA3", "Mac", "Cipher AES/CBC", "Signature mid-update",
        "StackWalker default");

    private static final boolean OPENJ9 = System.getProperty("java.vm.name", "").contains("OpenJ9");

    /**
     * Runs the method of the program, which prints to its field {@code report}, and returns the lines.
     */
    private static List<String> report(Class<?> program, String method, String... args) throws Throwable {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (PrintStream report = new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
            program.getField("report").set(null, report);
            program.getMethod(method, String[].class).invoke(null, (Object) args);
        }
        catch (InvocationTargetException e) {
            throw e.getCause();
        }
        return Arrays.asList(bytes.toString(StandardCharsets.UTF_8).split("\\R"));
    }

    /**
     * Returns the names of the cases reported by the lines with the prefix.
     */
    private static List<String> cases(List<String> report, String prefix) {
        return report.stream().filter(line -> line.startsWith(prefix))
            .map(line -> line.substring(prefix.length()).split(" \\| ")[0])
            .collect(Collectors.toList());
    }

    /**
     * A toolset other than the default one may refuse an object which is never copied for a reason of its own
     * before the cloner looks at its type, e.g. a final field which the JVM does not let reflection write: a
     * refusal of another kind, not a wrong clone.
     */
    private static final String REFUSED_IN_ANOTHER_WAY = " | expected UncopyableObjectException, got ClonerException";

    private static void assertNoDifferences(List<String> report, boolean defaults) {
        List<String> differences = cases(report.stream()
            .filter(line -> defaults || !line.contains(REFUSED_IN_ANOTHER_WAY))
            .collect(Collectors.toList()), "DIFF ");
        if (OPENJ9) {
            differences.removeIf(KNOWN_ON_OPENJ9::contains);
        }
        Assertions.assertEquals(List.of(), differences, () -> String.join("\n", report));
        Assertions.assertTrue(report.stream().anyMatch(line -> line.startsWith("# ok ")), report.toString());
        if (defaults) {
            // the name of a case ends with the kind of its elements
            List<String> unexpected = cases(report, "CLONEFAIL ").stream()
                .map(name -> name.replaceFirst("<\\w+>$", ""))
                .filter(name -> !REFUSED.contains(name))
                .collect(Collectors.toList());
            Assertions.assertEquals(List.of(), unexpected, () -> String.join("\n", report));
        }
    }

    @TestFactory
    Stream<DynamicTest> collections() {
        List<String[]> runs = new ArrayList<>();
        for (String toolset : new String[] {"defaults", "conservative", "reflection", "unsafe"}) {
            // the collection before the objects which refer to it, and after them
            runs.add(new String[] {toolset, "SEQUENTIAL", "cfirst"});
            runs.add(new String[] {toolset, "SEQUENTIAL", "clast"});
        }
        runs.add(new String[] {"defaults", "RECURSIVE", "cfirst"});
        runs.add(new String[] {"defaults", "PARALLEL", "cfirst"});
        return runs.stream().map(args -> DynamicTest.dynamicTest(String.join(" ", args),
            () -> assertNoDifferences(report(CollectionsSweep.class, "main", args), "defaults".equals(args[0]))));
    }

    @TestFactory
    Stream<DynamicTest> jdkTypes() {
        // not the toolset of reflection alone: it cannot read the constants of the JDK and fails in its own way
        return Stream.of(new String[] {"defaults", "SEQUENTIAL"}, new String[] {"defaults", "RECURSIVE"},
            new String[] {"defaults", "PARALLEL"}, new String[] {"conservative", "SEQUENTIAL"},
            new String[] {"unsafe", "SEQUENTIAL"})
            .map(args -> DynamicTest.dynamicTest(String.join(" ", args),
                () -> assertNoDifferences(report(JdkTypesSweep.class, "main", args), "defaults".equals(args[0]))));
    }

    /**
     * Loads the classes of a directory itself: the classes of the stress test are compiled twice.
     */
    private static final class OwnClasses extends URLClassLoader {

        OwnClasses(URL[] urls) {
            super(urls, SweepsTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null && name.startsWith("com.acme.sweeps.")) {
                    try {
                        loaded = findClass(name);
                    }
                    catch (ClassNotFoundException e) {
                        // a class of the test
                    }
                }
                return loaded != null ? loaded : super.loadClass(name, resolve);
            }
        }

    }

    /**
     * Runs the method of the program of the classes named by the system property, compiled for JDK 17, and returns
     * the lines of its report.
     */
    private static List<String> report(String property, String className, String method, String... args)
        throws Throwable {
        List<URL> urls = new ArrayList<>();
        for (String path : System.getProperty(property).split(File.pathSeparator)) {
            urls.add(new File(path).toURI().toURL());
        }
        try (OwnClasses loader = new OwnClasses(urls.toArray(new URL[0]))) {
            return report(loader.loadClass(className), method, args);
        }
    }

    @TestFactory
    Stream<DynamicTest> records() {
        Assumptions.assumeTrue(Runtime.version().feature() >= 17);
        return Stream.of("SEQUENTIAL", "RECURSIVE", "PARALLEL").map(mode -> DynamicTest.dynamicTest(mode,
            () -> assertNoDifferences(report("sweeps.records", "com.acme.sweeps.RecordsSweep", "main", "defaults",
                mode), true)));
    }

    @TestFactory
    Stream<DynamicTest> randomGraphs() {
        Assumptions.assumeTrue(Runtime.version().feature() >= 17);
        List<DynamicTest> tests = new ArrayList<>();
        for (String classes : new String[] {"stress", "stressEnhanced"}) {
            for (String family : new String[] {"1", "2", "3"}) {
                tests.add(DynamicTest.dynamicTest(classes + ", family " + family, () -> {
                    // graphs of up to 40 objects, cloned by eight cloners; the records of the third family check
                    // everything they reach, which takes time
                    List<String> report = report("sweeps." + classes, "com.acme.sweeps.Stress", "run", family,
                        "3".equals(family) ? "100" : "300", "40");
                    List<String> problems = report.stream()
                        .filter(line -> line.startsWith("seed ") || !line.endsWith("PROBLEMS 0"))
                        .collect(Collectors.toList());
                    Assertions.assertEquals(List.of(), problems, () -> String.join("\n", report));
                    Assertions.assertEquals(8, report.size(), report.toString());
                }));
            }
        }
        return tests.stream();
    }

}
