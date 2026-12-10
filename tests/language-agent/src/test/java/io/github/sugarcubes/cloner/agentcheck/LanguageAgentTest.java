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
package io.github.sugarcubes.cloner.agentcheck;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Constructor;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import io.github.sugarcubes.cloner.tools.BuildBytecode;
import io.github.sugarcubes.cloner.tools.enhancement.ClassHierarchy;
import io.github.sugarcubes.cloner.tools.enhancement.ClassInfo;
import io.github.sugarcubes.cloner.tools.enhancement.ClassMasks;
import io.github.sugarcubes.cloner.tools.enhancement.CopyConstructorEnhancer;

/**
 * The agent gives copy constructors to the classes of a JVM language which the build tools give them: every class of
 * the packages listed in {@code META-INF/sugar-cubes-cloner/copy-constructors} is loaded through the agent and
 * compared with the result of the build tools for its class file. Runs with the agent only, the system property
 * {@code cloner.agent}; the other tests of the module run with the agent too and clone the changed classes.
 */
class LanguageAgentTest {

    private static final String MARKER = "io.github.sugarcubes.cloner.generation.CopyConstructors";

    private static final String WILDCARD = ".**";

    private final ClassLoader loader = LanguageAgentTest.class.getClassLoader();

    @Test
    void agentChangesTheClassesWhichTheBuildToolsChange() throws Exception {
        Assumptions.assumeTrue(Boolean.getBoolean("cloner.agent"), "runs with the agent only");
        List<String> masks = masks();
        ClassHierarchy hierarchy = new ClassHierarchy(ClassMasks.of(masks)) {

            @Override
            protected ClassInfo find(String name) {
                byte[] bytes = classFile(name);
                return bytes != null ? ClassInfo.read(bytes, BuildBytecode.ASM) : null;
            }

            @Override
            protected boolean isLocal(String name) {
                return isTarget(name);
            }

        };
        List<String> classes = classes(masks);
        List<String> changed = new ArrayList<>();
        List<String> mismatches = new ArrayList<>();
        for (String name : classes) {
            String internalName = name.replace('.', '/');
            CopyConstructorEnhancer.Result result = CopyConstructorEnhancer.enhance(classFile(internalName), hierarchy,
                BuildBytecode.ASM);
            boolean expected = result.getStatus() == CopyConstructorEnhancer.Status.ENHANCED;
            boolean actual = hasCopyConstructor(Class.forName(name, false, loader));
            if (expected != actual) {
                mismatches.add(String.format("%s: the build tools %s it (%s)", name, expected ? "change" : "do not change",
                    result.getProblem() != null ? result.getProblem()
                        : hierarchy.neverCopied(internalName).orElse(result.getStatus().name())));
            }
            if (actual) {
                changed.add(name);
            }
        }
        Assertions.assertTrue(mismatches.isEmpty(), String.format("the agent changed %s; mismatches:%n%s", changed,
            String.join(System.lineSeparator(), mismatches)));
        Assertions.assertFalse(changed.isEmpty(), "no class got a copy constructor: " + classes);
    }

    /**
     * Returns the masks of the resources, the packages ending with {@code .**}.
     */
    private List<String> masks() throws IOException {
        List<String> masks = new ArrayList<>();
        for (URL resource : Collections.list(loader.getResources(ClassMasks.RESOURCE))) {
            masks.addAll(ClassMasks.parse(resource));
        }
        Assertions.assertTrue(masks.stream().allMatch(mask -> mask.endsWith(WILDCARD)), masks.toString());
        return masks;
    }

    /**
     * Returns the names of the classes of the packages of the masks in the directories of the classpath.
     */
    private List<String> classes(List<String> masks) throws IOException, URISyntaxException {
        List<String> classes = new ArrayList<>();
        for (String mask : masks) {
            String path = mask.substring(0, mask.length() - WILDCARD.length()).replace('.', '/');
            for (URL directory : Collections.list(loader.getResources(path))) {
                if (!directory.getProtocol().equals("file")) {
                    continue;
                }
                Path root = Paths.get(directory.toURI());
                try (Stream<Path> files = Files.walk(root)) {
                    files.map(file -> root.relativize(file).toString().replace(root.getFileSystem().getSeparator(), "/"))
                        .filter(file -> file.endsWith(".class"))
                        .map(file -> (path + "/" + file.substring(0, file.length() - ".class".length())).replace('/', '.'))
                        .forEach(classes::add);
                }
            }
        }
        return classes.stream().sorted().distinct().collect(Collectors.toList());
    }

    /**
     * Reads the class file as compiled, the agent changes only the loaded classes.
     */
    private byte[] classFile(String internalName) {
        try (InputStream in = loader.getResourceAsStream(internalName + ".class")) {
            if (in == null) {
                return null;
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int read; (read = in.read(buffer)) > 0; ) {
                bytes.write(buffer, 0, read);
            }
            return bytes.toByteArray();
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean hasCopyConstructor(Class<?> type) {
        return Arrays.stream(type.getDeclaredConstructors()).anyMatch(LanguageAgentTest::isCopyConstructor);
    }

    private static boolean isCopyConstructor(Constructor<?> constructor) {
        Class<?>[] parameters = constructor.getParameterTypes();
        return parameters.length == 3 && parameters[0].getName().equals(MARKER)
            && parameters[1] == constructor.getDeclaringClass() && constructor.isSynthetic();
    }

}
