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

import java.util.Collections;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

import io.github.sugarcubes.cloner.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.platform.JdkPlatform;
import io.github.sugarcubes.cloner.util.ClassUtils;

/**
 * Chooses the bytecode engine which changes the classes of a class loader: the ClassFile API of the JVM (JDK 24+),
 * otherwise ASM, if the cloner sees it or the class loader does.
 *
 * @author Maxim Butov
 */
final class BytecodeEngines {

    private static final String ASM_CLASS = "org.objectweb.asm.ClassWriter";

    /**
     * Engine of the JVM or of the ASM of the cloner, the same for all class loaders.
     */
    private final Optional<BytecodeBackend> common = commonEngine();

    /**
     * Engines on the ASM of other class loaders, by the class loader of ASM.
     */
    private final Map<ClassLoader, BytecodeBackend> bridged = Collections.synchronizedMap(new WeakHashMap<>());

    private static Optional<BytecodeBackend> commonEngine() {
        Optional<BytecodeBackend> jvm = JdkPlatform.current().classDefiner().classFileBackend();
        if (jvm.isPresent()) {
            return jvm;
        }
        if (ClassUtils.isClassAvailable(ASM_CLASS)) {
            return Optional.of(newBackend(BytecodeEngines.class.getClassLoader()));
        }
        return Optional.empty();
    }

    /**
     * Returns the engine for the classes of the class loader.
     *
     * @param loader class loader of the classes
     * @return engine, or empty if the JVM has no ClassFile API and neither the cloner nor the loader sees ASM
     */
    Optional<BytecodeBackend> forLoader(ClassLoader loader) {
        if (common.isPresent()) {
            return common;
        }
        ClassLoader asm;
        try {
            asm = Class.forName(ASM_CLASS, false, loader).getClassLoader();
        }
        catch (ClassNotFoundException | LinkageError e) {
            // no ASM
            return Optional.empty();
        }
        return Optional.of(bridged.computeIfAbsent(asm,
            key -> newBackend(new AsmBridgeLoader(BytecodeEngines.class.getClassLoader(), key))));
    }

    private static BytecodeBackend newBackend(ClassLoader loader) {
        try {
            return Class.forName(AsmBridgeLoader.BACKEND, true, loader).asSubclass(BytecodeBackend.class)
                .getConstructor().newInstance();
        }
        catch (ReflectiveOperationException e) {
            throw new IllegalStateException(String.format("Cannot create %s.", AsmBridgeLoader.BACKEND), e);
        }
    }

}
