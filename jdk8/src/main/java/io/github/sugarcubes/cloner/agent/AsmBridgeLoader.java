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
import java.io.UncheckedIOException;

import io.github.sugarcubes.cloner.enhancement.ClassFiles;

/**
 * Class loader of the ASM backend for the ASM of another class loader: defines {@code AsmBytecodeBackend} and its
 * nested classes from the class files of the cloner, takes the classes of ASM from the other loader and the rest from
 * the loader of the cloner. The backend uses only public members of its package, which it shares with the cloner by name
 * but not as a runtime package.
 *
 * @author Maxim Butov
 */
final class AsmBridgeLoader extends ClassLoader {

    /**
     * Binary name of the backend: not a class literal, which would load it with the ASM of the cloner.
     */
    static final String BACKEND = "io.github.sugarcubes.cloner.bytecode.AsmBytecodeBackend";

    private static final String ASM = "org.objectweb.asm.";

    static {
        registerAsParallelCapable();
    }

    private final ClassLoader asm;

    /**
     * Constructor.
     *
     * @param cloner class loader of the cloner
     * @param asm class loader which sees ASM
     */
    AsmBridgeLoader(ClassLoader cloner, ClassLoader asm) {
        super(cloner);
        this.asm = asm;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        if (name.startsWith(ASM)) {
            return asm.loadClass(name);
        }
        if (!name.equals(BACKEND) && !name.startsWith(BACKEND + "$")) {
            return super.loadClass(name, resolve);
        }
        synchronized (getClassLoadingLock(name)) {
            Class<?> type = findLoadedClass(name);
            if (type == null) {
                byte[] bytes = classFile(name);
                type = defineClass(name, bytes, 0, bytes.length);
            }
            if (resolve) {
                resolveClass(type);
            }
            return type;
        }
    }

    private byte[] classFile(String name) throws ClassNotFoundException {
        try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
            if (in == null) {
                throw new ClassNotFoundException(name);
            }
            return ClassFiles.readAll(in);
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

}
