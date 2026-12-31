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
import java.io.ObjectStreamClass;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.sugarcubes.cloner.tools.enhancement.CopyConstructorEnhancer.Status;

class ClassesDirectoryEnhancerTest {

    @Test
    void enhancesListedClasses(@TempDir Path dir) throws Exception {
        Samples.copyClasses(dir);
        List<String> warnings = new ArrayList<>();

        ClassesDirectoryEnhancer.Report report = ClassesDirectoryEnhancer.enhance(dir, Samples.classpath(),
            Samples.MASKS, warnings::add);

        Assertions.assertEquals(Samples.expectedEngine(), report.getEngine());
        Assertions.assertEquals(Samples.ENHANCED.size(), report.count(Status.ENHANCED), report.toString());
        Assertions.assertEquals(Samples.SKIPPED.size(), report.count(Status.SKIPPED), report.toString());
        Assertions.assertEquals(Samples.SKIPPED.size(), warnings.size());
        Assertions.assertTrue(warnings.stream().anyMatch(w -> w.contains("ExtendsArrayList")
            && w.contains("java.util.ArrayList")), warnings.toString());
        Assertions.assertTrue(warnings.stream().anyMatch(w -> w.contains("InstanceSerialVersion")
            && w.contains("serialVersionUID")), warnings.toString());
        Samples.assertEnhanced(dir);
    }

    @Test
    void enhancingIsIdempotent(@TempDir Path dir) throws Exception {
        Samples.copyClasses(dir);
        ClassesDirectoryEnhancer.enhance(dir, Samples.classpath(), Samples.MASKS, warning -> { });

        ClassesDirectoryEnhancer.Report report = ClassesDirectoryEnhancer.enhance(dir, Samples.classpath(),
            Samples.MASKS, warning -> { });

        Assertions.assertEquals(0, report.count(Status.ENHANCED));
        Assertions.assertEquals(Samples.ENHANCED.size(), report.count(Status.ALREADY_ENHANCED));
    }

    @Test
    void markerIsWrittenOnceAndRestored(@TempDir Path dir) throws Exception {
        Samples.copyClasses(dir);
        ClassesDirectoryEnhancer.enhance(dir, Samples.classpath(), Samples.MASKS, warning -> { });
        Path marker = dir.resolve(Samples.PATH + "/$CopyConstructor.class");
        byte[] bytes = Files.readAllBytes(marker);
        FileTime past = FileTime.fromMillis(0);
        Files.setLastModifiedTime(marker, past);

        ClassesDirectoryEnhancer.enhance(dir, Samples.classpath(), Samples.MASKS, warning -> { });
        Assertions.assertEquals(past, Files.getLastModifiedTime(marker));

        // a build which removes the files unknown to it, but not the enhanced classes
        Files.delete(marker);
        ClassesDirectoryEnhancer.enhance(dir, Samples.classpath(), Samples.MASKS, warning -> { });
        Assertions.assertArrayEquals(bytes, Files.readAllBytes(marker));
    }

    @Test
    void superclassMayBeEnhancedBeforeByOtherMasks(@TempDir Path dir) throws Exception {
        Samples.copyClasses(dir);
        List<String> warnings = new ArrayList<>();
        for (String name : new String[] {"Line", "DiscountLine"}) {
            ClassesDirectoryEnhancer.Report report = ClassesDirectoryEnhancer.enhance(dir, Samples.classpath(),
                Collections.singletonList(Samples.PACKAGE + "." + name), warnings::add);

            Assertions.assertEquals(1, report.count(Status.ENHANCED), report.toString());
        }
        Assertions.assertEquals(Collections.emptyList(), warnings);
    }

    private static void writeJar(Path jar, Path classes, String name) throws IOException {
        try (JarOutputStream output = new JarOutputStream(Files.newOutputStream(jar))) {
            output.putNextEntry(new JarEntry(Samples.PATH + "/" + name + ".class"));
            output.write(Samples.classFile(classes, name));
        }
    }

    /**
     * Two builds in one JVM: a daemon of a build tool.
     */
    @Test
    void jarBuiltAgainIsReadAgain(@TempDir Path dir, @TempDir Path library) throws Exception {
        Samples.copyClasses(dir);
        Samples.copyClasses(library);
        Path jar = library.resolve("library.jar");
        writeJar(jar, library, "Line");
        Files.delete(dir.resolve(Samples.PATH + "/Line.class"));
        List<File> classpath = new ArrayList<>(Samples.classpath());
        classpath.add(jar.toFile());
        List<String> masks = Collections.singletonList(Samples.PACKAGE + ".DiscountLine");
        List<String> warnings = new ArrayList<>();

        Assertions.assertEquals(1, ClassesDirectoryEnhancer.enhance(dir, classpath, masks, warnings::add)
            .count(Status.SKIPPED));
        Assertions.assertTrue(warnings.get(0).contains("Line has no copy constructor"), warnings.toString());

        ClassesDirectoryEnhancer.enhance(library, Samples.classpath(),
            Collections.singletonList(Samples.PACKAGE + ".Line"), warnings::add);
        writeJar(jar, library, "Line");
        Assertions.assertEquals(1, ClassesDirectoryEnhancer.enhance(dir, classpath, masks, warnings::add)
            .count(Status.ENHANCED), warnings.toString());
    }

    @Test
    void enhancedClassesAreClonedByCopyConstructors(@TempDir Path dir) throws Exception {
        Samples.copyClasses(dir);
        ClassesDirectoryEnhancer.enhance(dir, Samples.classpath(), Samples.MASKS, warning -> { });

        Samples.assertClonedByCopyConstructors(dir);
    }

    @Test
    void serialVersionIsKept(@TempDir Path dir) throws Exception {
        Samples.copyClasses(dir);
        ClassesDirectoryEnhancer.enhance(dir, Samples.classpath(), Samples.MASKS, warning -> { });
        ClassLoader loader = Samples.loader(dir);

        for (String name : new String[] {"Line", "DiscountLine"}) {
            Class<?> original = Class.forName(Samples.PACKAGE + "." + name);
            Class<?> enhanced = loader.loadClass(Samples.PACKAGE + "." + name);

            Assertions.assertNotSame(original, enhanced);
            Assertions.assertEquals(ObjectStreamClass.lookup(original).getSerialVersionUID(),
                ObjectStreamClass.lookup(enhanced).getSerialVersionUID(), name);
        }
    }

    @Test
    void classesOfUnsupportedVersionsAreSkipped(@TempDir Path dir) throws Exception {
        Samples.copyClasses(dir);
        Path order = dir.resolve(Samples.PATH + "/Order.class");
        byte[] bytes = Files.readAllBytes(order);
        // a Java version which no bytecode library knows yet
        bytes[6] = 0;
        bytes[7] = 99;
        Files.write(order, bytes);
        List<String> warnings = new ArrayList<>();

        ClassesDirectoryEnhancer.Report report = ClassesDirectoryEnhancer.enhance(dir, Samples.classpath(),
            Samples.MASKS, warnings::add);

        Assertions.assertEquals(1, report.count(Status.UNSUPPORTED), report.toString());
        Assertions.assertEquals(Samples.ENHANCED.size() - 1, report.count(Status.ENHANCED), report.toString());
        Assertions.assertTrue(report.toString().contains(", 1 of unsupported versions"), report.toString());
        Assertions.assertTrue(warnings.stream().anyMatch(w -> w.contains("class file version 99 is not supported")),
            warnings.toString());
        Assertions.assertArrayEquals(bytes, Files.readAllBytes(order));
    }

    @Test
    void noMasksNoChanges(@TempDir Path dir) throws Exception {
        Samples.copyClasses(dir);

        ClassesDirectoryEnhancer.Report report = ClassesDirectoryEnhancer.enhance(dir, Samples.classpath(),
            Collections.emptyList(), warning -> { });

        Assertions.assertEquals(0, report.count(Status.ENHANCED));
    }

    @Test
    void filesOutsideTheMasksAreNotRead(@TempDir Path dir) throws Exception {
        Samples.copyClasses(dir);
        // fixtures of a project among its resources: not classes
        Path fixtures = Files.createDirectories(dir.resolve("fixtures"));
        Files.write(fixtures.resolve("Empty.class"), new byte[0]);
        Files.write(fixtures.resolve("Truncated.class"),
            Arrays.copyOf(Files.readAllBytes(dir.resolve(Samples.PATH + "/Order.class")), 100));
        Files.write(fixtures.resolve("Text.class"), "not a class".getBytes(StandardCharsets.UTF_8));
        List<String> warnings = new ArrayList<>();

        ClassesDirectoryEnhancer.Report report = ClassesDirectoryEnhancer.enhance(dir, Samples.classpath(),
            Samples.MASKS, warnings::add);

        Assertions.assertEquals(Samples.ENHANCED.size(), report.count(Status.ENHANCED), report.toString());
        Assertions.assertEquals(Samples.SKIPPED.size(), warnings.size(), warnings.toString());
    }

    @Test
    void brokenClassFilesOfTheMasksAreReported(@TempDir Path dir) throws Exception {
        Samples.copyClasses(dir);
        Path classes = dir.resolve(Samples.PATH);
        Files.write(classes.resolve("Empty.class"), new byte[0]);
        Files.write(classes.resolve("Truncated.class"), Arrays.copyOf(Files.readAllBytes(classes.resolve("Order.class")),
            100));
        List<String> warnings = new ArrayList<>();

        ClassesDirectoryEnhancer.Report report = ClassesDirectoryEnhancer.enhance(dir, Samples.classpath(),
            Samples.MASKS, warnings::add);

        Assertions.assertEquals(Samples.ENHANCED.size(), report.count(Status.ENHANCED), report.toString());
        Assertions.assertTrue(warnings.stream().anyMatch(w -> w.contains("Empty") && w.contains("not a class file")),
            warnings.toString());
        Assertions.assertTrue(warnings.stream().anyMatch(w -> w.contains("Truncated") && w.contains("cannot be read")),
            warnings.toString());
    }

    /**
     * Fills the constant pool of the class file: valid, without room for the copy constructor.
     */
    private static byte[] withFullConstantPool(byte[] classFile) {
        int countOffset = 8;
        int count = (classFile[countOffset] & 0xFF) << 8 | (classFile[countOffset + 1] & 0xFF);
        int added = 0xFFFF - count;
        byte integer = 3;
        int size = 5;
        // the new constants go first after the old ones: before the access flags
        int end = constantPoolEnd(classFile, count);
        byte[] result = new byte[classFile.length + added * size];
        System.arraycopy(classFile, 0, result, 0, end);
        result[countOffset] = (byte) 0xFF;
        result[countOffset + 1] = (byte) 0xFF;
        for (int k = 0; k < added; k++) {
            result[end + k * size] = integer;
            result[end + k * size + 2] = (byte) (k >> 16);
            result[end + k * size + 3] = (byte) (k >> 8);
            result[end + k * size + 4] = (byte) k;
        }
        System.arraycopy(classFile, end, result, end + added * size, classFile.length - end);
        return result;
    }

    private static int constantPoolEnd(byte[] classFile, int count) {
        int offset = 10;
        for (int k = 1; k < count; k++) {
            int tag = classFile[offset];
            if (tag == 1) {
                offset += 3 + ((classFile[offset + 1] & 0xFF) << 8 | (classFile[offset + 2] & 0xFF));
            }
            else if (tag == 5 || tag == 6) {
                offset += 9;
                k++;
            }
            else if (tag == 7 || tag == 8 || tag == 16 || tag == 19 || tag == 20) {
                offset += 3;
            }
            else {
                offset += tag == 15 ? 4 : 5;
            }
        }
        return offset;
    }

    @Test
    void classWithoutRoomInItsConstantPoolIsReported(@TempDir Path dir) throws Exception {
        Samples.copyClasses(dir);
        Path node = dir.resolve(Samples.PATH + "/Node.class");
        byte[] full = withFullConstantPool(Files.readAllBytes(node));
        Files.write(node, full);
        List<String> warnings = new ArrayList<>();

        ClassesDirectoryEnhancer.Report report = ClassesDirectoryEnhancer.enhance(dir, Samples.classpath(),
            Samples.MASKS, warnings::add);

        Assertions.assertEquals(Samples.ENHANCED.size() - 1, report.count(Status.ENHANCED), report.toString());
        Assertions.assertTrue(warnings.stream().anyMatch(w -> w.contains("Node gets no copy constructor: the copy "
            + "constructor cannot be added")), warnings.toString());
        Assertions.assertArrayEquals(full, Files.readAllBytes(node));
    }

    @Test
    void damagedClassFileIsReported(@TempDir Path dir) throws Exception {
        for (String name : new String[] {"Order", "Line"}) {
            Samples.copyClasses(Files.createDirectories(dir.resolve(name)));
            Path file = dir.resolve(name).resolve(Samples.PATH + "/" + name + ".class");
            byte[] bytes = Files.readAllBytes(file);
            for (int position = 10; position < bytes.length; position += 7) {
                byte[] damaged = bytes.clone();
                damaged[position] ^= 0x55;
                Files.write(file, damaged);

                // a warning or an enhanced class, not an exception which does not name the file
                List<String> warnings = new ArrayList<>();
                ClassesDirectoryEnhancer.Report report = ClassesDirectoryEnhancer.enhance(dir.resolve(name),
                    Samples.classpath(), Collections.singletonList(Samples.PACKAGE + ".**"), warnings::add);
                Assertions.assertEquals(report.count(Status.SKIPPED), warnings.size(), warnings.toString());
            }
        }
    }

    @Test
    void classOfJavaNewerThanTheJvmOfTheBuildIsEnhanced(@TempDir Path dir) throws Exception {
        Samples.copyClasses(dir);
        Path order = dir.resolve(Samples.PATH + "/Order.class");
        byte[] bytes = Files.readAllBytes(order);
        // compiled by a toolchain newer than the JVM of the build: the ClassFile API of that JVM does not read it,
        // the ASM of the build tools does
        int newer = Math.max(Runtime.version().feature(), 17) + 44 + 1;
        bytes[6] = 0;
        bytes[7] = (byte) newer;
        Files.write(order, bytes);
        List<String> warnings = new ArrayList<>();

        ClassesDirectoryEnhancer.Report report = ClassesDirectoryEnhancer.enhance(dir, Samples.classpath(),
            Samples.MASKS, warnings::add);

        Assertions.assertEquals(0, report.count(Status.UNSUPPORTED), warnings.toString());
        Assertions.assertEquals(Samples.ENHANCED.size(), report.count(Status.ENHANCED), report.toString());
        byte[] enhanced = Files.readAllBytes(order);
        Assertions.assertTrue(enhanced.length > bytes.length);
        Assertions.assertEquals(newer, enhanced[7]);
    }

}
