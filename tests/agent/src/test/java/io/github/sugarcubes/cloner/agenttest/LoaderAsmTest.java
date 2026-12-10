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
package io.github.sugarcubes.cloner.agenttest;

import java.io.File;
import java.lang.ref.WeakReference;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.github.sugarcubes.cloner.Cloners;

/**
 * The cloner does not see ASM, the JVM has no ClassFile API: the agent changes the classes of a class loader by the
 * ASM which that loader sees. The loader gets the classes and ASM from the system property {@code loader.classpath}.
 */
class LoaderAsmTest {

    @Test
    void classesOfLoaderWithAsmGetCopyConstructors() throws Exception {
        Assertions.assertThrows(ClassNotFoundException.class, () -> Class.forName("org.objectweb.asm.ClassWriter"));

        try (URLClassLoader loader = new URLClassLoader(urls(System.getProperty("loader.classpath")),
            ClassLoader.getSystemClassLoader())) {
            Class<?> type = loader.loadClass("com.acme.loaded.Item");

            Assertions.assertTrue(CopyConstructorChecks.hasCopyConstructor(type));
            Object item = type.getConstructor(String.class).newInstance("tea");
            Object clone = Cloners.clone(item);
            Assertions.assertNotSame(item, clone);
            Assertions.assertEquals("tea", type.getMethod("getName").invoke(clone));
            Assertions.assertNotSame(type.getMethod("getTags").invoke(item), type.getMethod("getTags").invoke(clone));
            Assertions.assertEquals(type.getMethod("getTags").invoke(item), type.getMethod("getTags").invoke(clone));
        }
    }

    /**
     * The agent keeps the engine made for the ASM of a class loader as long as that loader lives, not longer: an
     * application which is deployed again leaves no class loader behind.
     */
    @Test
    void closedLoadersWithAsmAreCollected() throws Exception {
        List<WeakReference<ClassLoader>> loaders = new ArrayList<>();
        for (int k = 0; k < 5; k++) {
            try (URLClassLoader loader = new URLClassLoader(urls(System.getProperty("loader.classpath")),
                ClassLoader.getSystemClassLoader())) {
                Assertions.assertTrue(CopyConstructorChecks.hasCopyConstructor(loader.loadClass("com.acme.loaded.Item")));
                loaders.add(new WeakReference<>(loader));
            }
        }

        for (int attempt = 0; attempt < 50 && alive(loaders) > 0; attempt++) {
            System.gc();
            Thread.sleep(100);
        }

        Assertions.assertEquals(0, alive(loaders));
    }

    private static long alive(List<WeakReference<ClassLoader>> loaders) {
        return loaders.stream().filter(loader -> loader.get() != null).count();
    }

    private static URL[] urls(String classpath) throws MalformedURLException {
        List<URL> urls = new ArrayList<>();
        for (String path : classpath.split(File.pathSeparator)) {
            urls.add(new File(path).toURI().toURL());
        }
        return urls.toArray(new URL[0]);
    }

}
