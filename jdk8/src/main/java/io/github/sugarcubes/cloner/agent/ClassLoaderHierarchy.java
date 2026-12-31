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

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import io.github.sugarcubes.cloner.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.enhancement.ClassFiles;
import io.github.sugarcubes.cloner.enhancement.ClassHierarchy;
import io.github.sugarcubes.cloner.enhancement.ClassInfo;
import io.github.sugarcubes.cloner.enhancement.ClassMasks;
import io.github.sugarcubes.cloner.enhancement.CopyConstructorEnhancer;

/**
 * Classes as the agent sees them when a class loader loads a class: their class files are the resources of the loader,
 * since a superclass is loaded after the subclass is transformed. A class is enhanced if it was not loaded before the
 * agent started; its masks are those of the loader which defines it, by parent-first delegation the topmost loader
 * which finds its class file.
 *
 * @author Maxim Butov
 */
final class ClassLoaderHierarchy extends ClassHierarchy {

    private static final String CLASS_FILE = ".class";

    private final ClassLoader loader;

    private final BytecodeBackend backend;

    private final Function<ClassLoader, ClassMasks> masks;

    private final Set<String> loadedBefore;

    private final Map<String, String> loadedMarkers;

    private final Map<String, ClassInfo> cache = new HashMap<>();

    /**
     * Constructor.
     *
     * @param loader class loader of the transformed class
     * @param backend engine which reads class files
     * @param masks masks of a class loader
     * @param loadedBefore internal names of the classes loaded before the agent started
     * @param loadedMarkers markers of the copy constructors of a class which is redefined and of its superclasses, by
     *     internal names: the redefinition may not change the constructors
     */
    ClassLoaderHierarchy(ClassLoader loader, BytecodeBackend backend, Function<ClassLoader, ClassMasks> masks,
        Set<String> loadedBefore, Map<String, String> loadedMarkers) {
        super(masks.apply(loader));
        this.loader = loader;
        this.backend = backend;
        this.masks = masks;
        this.loadedBefore = loadedBefore;
        this.loadedMarkers = loadedMarkers;
    }

    @Override
    protected ClassInfo find(String name) {
        if (cache.containsKey(name)) {
            return cache.get(name);
        }
        ClassInfo info = read(name);
        cache.put(name, info);
        return info;
    }

    private ClassInfo read(String name) {
        try (InputStream in = loader.getResourceAsStream(name + CLASS_FILE)) {
            if (in == null) {
                return null;
            }
            return read(ClassFiles.readAll(in), backend);
        }
        catch (IOException e) {
            return null;
        }
    }

    /**
     * The marker of the cloner: a transformer cannot add a class to the package of the transformed one.
     */
    @Override
    protected String newMarker(String name) {
        return loadedMarkers.getOrDefault(name, CopyConstructorEnhancer.clonerMarker());
    }

    @Override
    protected boolean isLocal(String name) {
        return !loadedBefore.contains(name);
    }

    @Override
    public boolean isTarget(String name) {
        ClassLoader defining = definingLoader(name);
        return defining != null && masks.apply(defining).matches(name.replace('/', '.'));
    }

    /**
     * Returns the loader which defines the class by parent-first delegation: the topmost loader which finds its class
     * file, or {@code null} if no loader finds it.
     */
    private ClassLoader definingLoader(String name) {
        List<ClassLoader> chain = new ArrayList<>();
        for (ClassLoader current = loader; current != null; current = current.getParent()) {
            chain.add(current);
        }
        Collections.reverse(chain);
        String resource = name + CLASS_FILE;
        for (ClassLoader current : chain) {
            if (current.getResource(resource) != null) {
                return current;
            }
        }
        return null;
    }

}
