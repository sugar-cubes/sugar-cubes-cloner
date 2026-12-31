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
package io.github.sugarcubes.cloner.agent;

import java.io.UncheckedIOException;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import java.security.ProtectionDomain;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import io.github.sugarcubes.cloner.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.enhancement.ClassMasks;
import io.github.sugarcubes.cloner.enhancement.CopyConstructorEnhancer;

/**
 * Adds copy constructors to the classes listed in the resources {@value ClassMasks#RESOURCE} of their class loaders
 * when the classes are loaded, as the build tools add them at build time. Only classes loaded after the agent started
 * get them: the JVM does not let an agent add constructors to loaded classes. A class which has got the constructor
 * gets it again when it is redefined (HotSwap of a debugger), which may not change the members of the class.
 *
 * <p>The class loader of a class must see the cloner, whose classes the constructor calls. The class files are changed
 * by the ClassFile API of the JVM (JDK 24+) or by ASM which the cloner or the class loader sees; without an engine the
 * classes stay as they are, the cloner copies them by fields.</p>
 *
 * @author Maxim Butov
 */
final class CopyConstructorTransformer implements ClassFileTransformer {

    private static final String COPY_CONSTRUCTORS = "io.github.sugarcubes.cloner.generation.CopyConstructors";

    /**
     * Packages of the classes which the transformer uses itself: changing them while they are loaded would load them
     * again. They are matched by internal names.
     */
    private static final String[] OWN_PACKAGES = {"io/github/sugarcubes/cloner/", "org/objectweb/asm/"};

    private final BytecodeEngines engines = new BytecodeEngines();

    private final Map<ClassLoader, ClassMasks> masks = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Internal names of the classes loaded before the transformer was added, {@code null} until they are known.
     */
    private volatile Set<String> loadedBefore;

    /**
     * Class loaders which were reported once.
     */
    private final Map<ClassLoader, Boolean> reported = Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Adds the transformer: the classes loaded from now on get copy constructors.
     *
     * @param instrumentation instrumentation
     */
    static void install(Instrumentation instrumentation) {
        CopyConstructorTransformer transformer = new CopyConstructorTransformer();
        instrumentation.addTransformer(transformer);
        // after adding: a class loaded in between is skipped and counted as loaded before
        transformer.loadedBefore = Arrays.stream(instrumentation.getAllLoadedClasses())
            .map(type -> type.getName().replace('.', '/'))
            .collect(Collectors.toSet());
    }

    @Override
    // null leaves the class as it is, see ClassFileTransformer
    @SuppressWarnings("PMD.ReturnEmptyCollectionRatherThanNull")
    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined,
        ProtectionDomain protectionDomain, byte[] classfileBuffer) {
        Set<String> loaded = loadedBefore;
        if (loader == null || className == null || loaded == null
            || Arrays.stream(OWN_PACKAGES).anyMatch(className::startsWith)
            || (classBeingRedefined != null && !CopyConstructorEnhancer.markerOf(classBeingRedefined).isPresent())) {
            // a class redefined, e.g. by HotSwap of a debugger, keeps the copy constructor which it has got here
            return null;
        }
        try {
            return masksOf(loader).matches(className.replace('/', '.')) ? enhance(loader, className, classfileBuffer,
                loaded, classBeingRedefined) : null;
        }
        catch (RuntimeException | LinkageError e) {
            // the boundary of the JVM, which would drop the exception silently
            AgentLog.warning(String.format("Copy constructors: cannot enhance %s.", className.replace('/', '.')), e);
            return null;
        }
    }

    /**
     * Adds the copy constructor to a class which matches the masks.
     *
     * @return new class file, or {@code null} if the class stays as it is
     */
    @SuppressWarnings("PMD.ReturnEmptyCollectionRatherThanNull")
    private byte[] enhance(ClassLoader loader, String className, byte[] bytes, Set<String> loaded,
        Class<?> redefined) {
        if (!seesCloner(loader)) {
            reportOnce(loader, "Copy constructors: the class loader %s does not see the cloner, its classes get no "
                + "copy constructors.", loader);
            return null;
        }
        Optional<BytecodeBackend> backend = engines.forLoader(loader);
        if (!backend.isPresent()) {
            reportOnce(loader, "Copy constructors: no bytecode engine for the classes of %s: the JVM has no "
                + "ClassFile API (JDK 24+), and neither the cloner nor the class loader sees ASM 9 or newer.", loader);
            return null;
        }
        ClassLoaderHierarchy hierarchy = new ClassLoaderHierarchy(loader, backend.get(), this::masksOf, loaded,
            loadedMarkers(className, redefined));
        CopyConstructorEnhancer.Result result = CopyConstructorEnhancer.enhance(bytes, hierarchy, backend.get(),
            addedFields(redefined));
        switch (result.getStatus()) {
            case ENHANCED:
                return result.getBytes();
            case SKIPPED:
            case UNSUPPORTED:
                AgentLog.warning(String.format("Copy constructors: %s gets no copy constructor: %s.",
                    className.replace('/', '.'), result.getProblem()));
                return null;
            case ALREADY_ENHANCED:
            case IGNORED:
                return null;
            default:
                throw new IllegalStateException(String.valueOf(result.getStatus()));
        }
    }

    /**
     * Tells which static fields a class may get with its copy constructor: any for a class being loaded; a class which
     * is redefined cannot get new fields, only the ones which the loaded class declares.
     */
    private static Predicate<String> addedFields(Class<?> redefined) {
        if (redefined == null) {
            return name -> true;
        }
        Set<String> declared = Arrays.stream(redefined.getDeclaredFields()).map(Field::getName)
            .collect(Collectors.toSet());
        return declared::contains;
    }

    /**
     * Returns the markers of the copy constructors which a class being redefined and its superclasses have got when they
     * were loaded, from the build tools or from the agent: the class keeps its constructor, which calls the one of the
     * superclass.
     */
    private static Map<String, String> loadedMarkers(String className, Class<?> redefined) {
        Map<String, String> markers = new HashMap<>();
        if (redefined != null) {
            CopyConstructorEnhancer.markerOf(redefined).ifPresent(marker -> markers.put(className, marker));
            for (Class<?> type = redefined.getSuperclass(); type != null; type = type.getSuperclass()) {
                String name = type.getName().replace('.', '/');
                CopyConstructorEnhancer.markerOf(type).ifPresent(marker -> markers.put(name, marker));
            }
        }
        return markers;
    }

    /**
     * Returns the masks of the class loader. They are read outside of the lock of the map: a class loader finds
     * resources by its own code, which may load classes and wait for a thread which loads them, and that thread comes
     * here too. Threads may read the same masks twice, the first ones stay.
     */
    private ClassMasks masksOf(ClassLoader loader) {
        ClassMasks known = masks.get(loader);
        if (known != null) {
            return known;
        }
        ClassMasks read = readMasks(loader);
        ClassMasks first = masks.putIfAbsent(loader, read);
        return first != null ? first : read;
    }

    private static ClassMasks readMasks(ClassLoader loader) {
        try {
            return ClassMasks.read(loader);
        }
        catch (UncheckedIOException | IllegalArgumentException e) {
            AgentLog.warning(String.format("Copy constructors: cannot read the masks of %s.", loader), e);
            return ClassMasks.NONE;
        }
    }

    /**
     * Tells whether the class loader resolves the class called by copy constructors to the one of the cloner.
     */
    private static boolean seesCloner(ClassLoader loader) {
        try {
            return Class.forName(COPY_CONSTRUCTORS, false, loader).getClassLoader()
                == CopyConstructorTransformer.class.getClassLoader();
        }
        catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    private void reportOnce(ClassLoader loader, String format, Object... args) {
        if (reported.put(loader, Boolean.TRUE) == null) {
            AgentLog.warning(String.format(format, args));
        }
    }

}
