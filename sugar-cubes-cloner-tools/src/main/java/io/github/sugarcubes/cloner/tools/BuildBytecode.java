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

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.zip.ZipFile;

import io.github.sugarcubes.cloner.tools.bytecode.AsmBytecodeBackend;
import io.github.sugarcubes.cloner.tools.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.tools.bytecode.ClassStructure;
import io.github.sugarcubes.cloner.tools.bytecode.FieldSpec;
import io.github.sugarcubes.cloner.tools.bytecode.MethodSpec;

/**
 * Bytecode engine of a build: the ClassFile API of the JVM on JDK 24+, otherwise ASM, which the build tools depend on.
 *
 * <p>The build tools hold no classes of Java 24: some Gradle versions cannot read them on the classpath of a plugin. The
 * engine on the ClassFile API is the one of the cloner on the classpath of the compilation, which a project with copy
 * constructors depends on: its multi-release jar is opened by a {@link ClonerLoader}, which moves the engine to the
 * package {@code bytecode} of the build tools, so the engine implements the interface of the build tools. An engine of
 * another version of the cloner which does not fit gives way to ASM.</p>
 *
 * @author Maxim Butov
 */
public final class BuildBytecode implements Closeable {

    /**
     * ASM, the dependency of the build tools.
     */
    public static final BytecodeBackend ASM = new AsmBytecodeBackend();

    /**
     * A class of every version of the cloner, in the base of its multi-release jar.
     */
    static final String CLONER_CLASS = "io/github/sugarcubes/cloner/Cloners.class";

    private static final String CLASS_FILE_BACKEND = ClonerLoader.CLASS_FILE_CLASSES + "BytecodeBackend";

    private static final int CLASS_FILE_API = 24;

    private final BytecodeBackend backend;

    private final URLClassLoader loader;

    /**
     * Why classes enhanced by these tools would not work with the cloner of the compilation, {@code null} if they
     * work or no cloner is found.
     */
    private final String clonerProblem;

    private BuildBytecode(BytecodeBackend backend, URLClassLoader loader, String clonerProblem) {
        this.backend = backend;
        this.loader = loader;
        this.clonerProblem = clonerProblem;
    }

    /**
     * Chooses the engine for the classpath of a compilation.
     *
     * @param classpath classpath, which may hold the cloner
     * @return engine, to close when the build is done with it
     */
    public static BuildBytecode forClasspath(Collection<File> classpath) {
        for (File file : classpath) {
            if (holdsCloner(file)) {
                try {
                    return forCloner(file.toURI().toURL());
                }
                catch (MalformedURLException e) {
                    // not a file of the classpath
                    return asm();
                }
            }
        }
        return asm();
    }

    /**
     * Chooses the engine for the cloner at the location.
     *
     * @param cloner jar or directory of the cloner, {@code null} if unknown
     * @return engine, to close when the build is done with it
     */
    public static BuildBytecode forCloner(URL cloner) {
        if (cloner == null) {
            return asm();
        }
        String problem = ClonerContract.problem(cloner, ASM).orElse(null);
        if (featureVersion() < CLASS_FILE_API) {
            return new BuildBytecode(ASM, null, problem);
        }
        URLClassLoader loader = new ClonerLoader(cloner, BuildBytecode.class.getClassLoader());
        try {
            Class<?> type = loader.loadClass(CLASS_FILE_BACKEND);
            if (BytecodeBackend.class.isAssignableFrom(type) && implementsAll(type)) {
                // a class of the package of the cloner, not public since 2.4.0
                Constructor<?> constructor = type.getDeclaredConstructor();
                constructor.setAccessible(true);
                BytecodeBackend jvm = (BytecodeBackend) constructor.newInstance();
                return new BuildBytecode(new FallbackBackend(jvm, ASM), loader, problem);
            }
        }
        catch (ReflectiveOperationException | LinkageError e) {
            // an old cloner, which does not fit
        }
        close(loader);
        return new BuildBytecode(ASM, null, problem);
    }

    /**
     * Chooses the engine for the cloner whose class {@code io.github.sugarcubes.cloner.Cloners} is found at the URI.
     *
     * @param clonerClass URI of the class file, in a jar ({@code jar:file:...!/...}) or in a directory
     * @return engine, to close when the build is done with it
     */
    public static BuildBytecode forClonerClass(URI clonerClass) {
        String uri = clonerClass.toString();
        int entry = uri.indexOf("!/");
        try {
            if ("jar".equals(clonerClass.getScheme()) && entry > 0) {
                return forCloner(new URI(uri.substring("jar:".length(), entry)).toURL());
            }
            if ("file".equals(clonerClass.getScheme()) && uri.endsWith(CLONER_CLASS)) {
                return forCloner(new URI(uri.substring(0, uri.length() - CLONER_CLASS.length())).toURL());
            }
        }
        catch (URISyntaxException | MalformedURLException | IllegalArgumentException e) {
            // not a location of files
        }
        return asm();
    }

    /**
     * Returns ASM.
     *
     * @return engine
     */
    public static BuildBytecode asm() {
        return new BuildBytecode(ASM, null, null);
    }

    /**
     * Tells why classes enhanced by these tools would not work with the cloner of the compilation: the cloner is
     * older than the tools.
     *
     * @return the problem, empty if there is none or no cloner is found
     */
    public Optional<String> getClonerProblem() {
        return Optional.ofNullable(clonerProblem);
    }

    /**
     * Returns the engine.
     *
     * @return engine
     */
    public BytecodeBackend getBackend() {
        return backend;
    }

    /**
     * Returns the name of the engine in use.
     *
     * @return {@code ClassFile API} or {@code ASM}
     */
    public String getName() {
        BytecodeBackend current = backend instanceof FallbackBackend ? ((FallbackBackend) backend).current : backend;
        return current == ASM ? "ASM" : "ClassFile API";
    }

    @Override
    public void close() {
        if (loader != null) {
            close(loader);
        }
    }

    private static void close(URLClassLoader loader) {
        try {
            loader.close();
        }
        catch (IOException e) {
            // the jar stays open until the loader is collected
        }
    }

    private static boolean holdsCloner(File file) {
        if (file.isDirectory()) {
            return new File(file, CLONER_CLASS).isFile();
        }
        if (!file.isFile()) {
            return false;
        }
        try (ZipFile zip = new ZipFile(file)) {
            return zip.getEntry(CLONER_CLASS) != null;
        }
        catch (IOException e) {
            // not a jar
            return false;
        }
    }

    /**
     * Tells whether the class implements every method of the engine of the build tools, not only of an older version.
     */
    private static boolean implementsAll(Class<?> type) {
        for (Method method : BytecodeBackend.class.getMethods()) {
            try {
                if (Modifier.isAbstract(type.getMethod(method.getName(), method.getParameterTypes()).getModifiers())) {
                    return false;
                }
            }
            catch (NoSuchMethodException e) {
                return false;
            }
        }
        return true;
    }

    /**
     * Returns the feature version of the running JDK: the specification version is {@code 1.8} on JDK 8.
     */
    private static int featureVersion() {
        String version = System.getProperty("java.specification.version");
        return version.startsWith("1.") ? Integer.parseInt(version.substring(2)) : Integer.parseInt(version);
    }

    /**
     * The engine of the cloner until it fails to link with the classes of the build tools, of another version; ASM
     * after that, and for a class file of a Java version which the engine of the cloner, the ClassFile API of the
     * JVM of the build, does not read yet: a class compiled by a toolchain newer than that JVM.
     */
    private static final class FallbackBackend implements BytecodeBackend {

        private final BytecodeBackend fallback;

        private volatile BytecodeBackend current;

        FallbackBackend(BytecodeBackend primary, BytecodeBackend fallback) {
            this.current = primary;
            this.fallback = fallback;
        }

        private BytecodeBackend fallBack(LinkageError e) {
            if (current == fallback) {
                throw e;
            }
            current = fallback;
            return fallback;
        }

        @Override
        public byte[] write(int version, String name, String superName, List<FieldSpec> fields,
            List<MethodSpec> methods) {
            try {
                return current.write(version, name, superName, fields, methods);
            }
            catch (LinkageError e) {
                return fallBack(e).write(version, name, superName, fields, methods);
            }
        }

        /**
         * Returns the engine for the class file: the current one if it reads the version of the file.
         */
        private BytecodeBackend engineOf(byte[] bytes) {
            BytecodeBackend engine = current;
            try {
                return engine == fallback || engine.canRead(bytes) ? engine : fallback;
            }
            catch (LinkageError e) {
                return fallBack(e);
            }
        }

        @Override
        public boolean canRead(byte[] bytes) {
            return engineOf(bytes).canRead(bytes);
        }

        @Override
        public ClassStructure read(byte[] bytes) {
            BytecodeBackend engine = engineOf(bytes);
            try {
                return engine.read(bytes);
            }
            catch (LinkageError e) {
                return fallBack(e).read(bytes);
            }
        }

        @Override
        public byte[] addMembers(byte[] bytes, List<FieldSpec> fields, List<MethodSpec> methods) {
            BytecodeBackend engine = engineOf(bytes);
            try {
                return engine.addMembers(bytes, fields, methods);
            }
            catch (LinkageError e) {
                return fallBack(e).addMembers(bytes, fields, methods);
            }
        }

    }

}
