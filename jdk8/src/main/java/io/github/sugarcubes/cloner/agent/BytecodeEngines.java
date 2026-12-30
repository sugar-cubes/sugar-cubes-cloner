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

import java.util.Arrays;
import java.util.Optional;

import io.github.sugarcubes.cloner.bytecode.BytecodeBackend;
import io.github.sugarcubes.cloner.platform.JdkPlatform;

/**
 * Chooses the bytecode engine which changes the classes of a class loader: the ClassFile API of the JVM (JDK 24+),
 * otherwise ASM 9 or newer, if the cloner sees it or the class loader does.
 *
 * @author Maxim Butov
 */
final class BytecodeEngines {

    private static final String ASM_CLASS = "org.objectweb.asm.Opcodes";

    /**
     * The version of the API which the engine asks ASM for, a constant of {@link #ASM_CLASS} since ASM 9.
     */
    private static final String ASM_VERSION = "ASM9";

    /**
     * Engine of the JVM or of the ASM of the cloner, the same for all class loaders.
     */
    private final Optional<BytecodeBackend> common = commonEngine();

    /**
     * Engines on the ASM of other class loaders, by the class of ASM. The engine refers to the class loader of ASM:
     * kept by the class, it lives as long as that loader and does not hold it, as a value of a weak map would.
     */
    private final ClassValue<BytecodeBackend> bridged = new ClassValue<BytecodeBackend>() {

        @Override
        protected BytecodeBackend computeValue(Class<?> asm) {
            return newBackend(new AsmBridgeLoader(BytecodeEngines.class.getClassLoader(), asm.getClassLoader()));
        }

    };

    private static Optional<BytecodeBackend> commonEngine() {
        Optional<BytecodeBackend> jvm = JdkPlatform.current().classDefiner().classFileBackend();
        if (jvm.isPresent()) {
            return jvm;
        }
        ClassLoader loader = BytecodeEngines.class.getClassLoader();
        return findAsm(loader).map(asm -> {
            // a named module of the cloner reads ASM on the class path only so
            JdkPlatform.current().lowLevelAccess().read(asm);
            return newBackend(loader);
        });
    }

    /**
     * Finds the ASM which the class loader sees. An ASM older than 9, e.g. of another library, does not fit.
     */
    private static Optional<Class<?>> findAsm(ClassLoader loader) {
        try {
            Class<?> asm = Class.forName(ASM_CLASS, false, loader);
            return Arrays.stream(asm.getFields()).anyMatch(field -> ASM_VERSION.equals(field.getName()))
                ? Optional.of(asm) : Optional.empty();
        }
        catch (ClassNotFoundException | LinkageError e) {
            return Optional.empty();
        }
    }

    /**
     * Returns the engine for the classes of the class loader.
     *
     * @param loader class loader of the classes
     * @return engine, or empty if the JVM has no ClassFile API and neither the cloner nor the loader sees ASM 9+
     */
    Optional<BytecodeBackend> forLoader(ClassLoader loader) {
        return common.isPresent() ? common : findAsm(loader).map(bridged::get);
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
