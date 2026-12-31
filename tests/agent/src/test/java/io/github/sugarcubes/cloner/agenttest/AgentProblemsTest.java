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

import java.io.IOException;
import java.lang.instrument.ClassFileTransformer;
import java.lang.ref.WeakReference;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import com.acme.model.Exporter;
import com.acme.model.Line;
import com.acme.other.Library;
import com.acme.other.LibraryExporter;
import com.acme.other.Optional;
import com.acme.other.Unlisted;

/**
 * The agent with classes which refer to absent classes and with class loaders which fail.
 */
class AgentProblemsTest {

    private static final URL CLASSES = Line.class.getProtectionDomain().getCodeSource().getLocation();

    /**
     * Defines the classes of the tests itself, without the class of the optional library.
     */
    private static final class WithoutOptional extends URLClassLoader {

        WithoutOptional() {
            super(new URL[] {CLASSES}, AgentProblemsTest.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (name.equals(Optional.class.getName())) {
                throw new ClassNotFoundException(name);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded != null) {
                    return loaded;
                }
                return name.startsWith("com.acme.") ? findClass(name) : super.loadClass(name, resolve);
            }
        }

    }

    /**
     * Redefines the class of the loader by its class file without a copy constructor.
     */
    private static String redefine(ClassLoader loader, Class<?> type) throws Exception {
        return redefine(loader, type, type);
    }

    private static String redefine(ClassLoader loader, Class<?> type, Class<?> classFile) throws Exception {
        ClassFileTransformer transformer = AgentTransformer.create();
        Class<?> loaded = loader.loadClass(type.getName());
        Assertions.assertSame(loader, loaded.getClassLoader());
        byte[] bytes = transformer.transform(loader, classFile.getName().replace('.', '/'), loaded, null,
            AgentTransformer.classFile(classFile));
        return bytes == null ? null : new String(bytes, StandardCharsets.ISO_8859_1);
    }

    @Test
    void redefinedClassWithAbsentClassKeepsItsMembers() throws Exception {
        try (URLClassLoader loader = new WithoutOptional()) {
            Class<?> loaded = loader.loadClass(Exporter.class.getName());
            Assertions.assertThrows(NoClassDefFoundError.class, loaded::getDeclaredConstructors);
            Assertions.assertThrows(NoClassDefFoundError.class, loaded::getDeclaredFields);

            String redefined = redefine(loader, Exporter.class);

            Assertions.assertTrue(redefined.contains("(Lio/github/sugarcubes/cloner/generation/CopyConstructor;"
                + "Lcom/acme/model/Exporter;Ljava/lang/Object;)"));
            Assertions.assertTrue(redefined.contains("serialVersionUID"));
        }
    }

    @Test
    void redefinedSubclassOfClassWithAbsentClassKeepsItsConstructor() throws Exception {
        try (URLClassLoader loader = new WithoutOptional()) {
            String redefined = redefine(loader, Exporter.OfFiles.class);

            Assertions.assertTrue(redefined.contains("(Lio/github/sugarcubes/cloner/generation/CopyConstructor;"
                + "Lcom/acme/model/Exporter$OfFiles;Ljava/lang/Object;)"));
        }
    }

    @Test
    void redefinedClassGetsNoMembersWhichItDoesNotHave() throws Exception {
        try (URLClassLoader loader = new WithoutOptional()) {
            Class<?> plain = loader.loadClass(LibraryExporter.Plain.class.getName());
            Assertions.assertThrows(NoClassDefFoundError.class, plain::getDeclaredConstructors);

            // the class file of a listed class stands for the class compiled again
            Assertions.assertNull(redefine(loader, LibraryExporter.Plain.class, Exporter.class));
            String ofBuildTools = redefine(loader, LibraryExporter.class, Exporter.class);

            Assertions.assertTrue(ofBuildTools
                .contains("(Lcom/acme/other/$CopyConstructor;Lcom/acme/model/Exporter;Ljava/lang/Object;)"));
            Assertions.assertFalse(ofBuildTools.contains("serialVersionUID"));
        }
    }

    /**
     * Fails to find resources, e.g. a class loader of an application which is stopped.
     */
    private static final class FailingLoader extends URLClassLoader {

        FailingLoader() {
            super(new URL[] {CLASSES}, AgentProblemsTest.class.getClassLoader());
        }

        Class<?> load(Class<?> type) throws ClassNotFoundException {
            return findClass(type.getName());
        }

        @Override
        public Enumeration<URL> findResources(String name) throws IOException {
            throw new IllegalStateException("The application is stopped.");
        }

    }

    /**
     * Counts the messages of the agent.
     */
    private static final class Messages extends Handler {

        final List<String> causes = new ArrayList<>();

        @Override
        public void publish(LogRecord message) {
            causes.add(String.valueOf(message.getThrown()));
        }

        @Override
        public void flush() {
            // nothing is buffered
        }

        @Override
        public void close() {
            // nothing is open
        }

    }

    private static WeakReference<ClassLoader> loadByFailingLoader() throws Exception {
        try (FailingLoader loader = new FailingLoader()) {
            for (Class<?> type : new Class<?>[] {Unlisted.class, Library.class, Line.class}) {
                Assertions.assertSame(loader, loader.load(type).getClassLoader());
            }
            return new WeakReference<>(loader);
        }
    }

    @Test
    void failingLoaderIsReportedOnce() throws Exception {
        Logger logger = Logger.getLogger("io.github.sugarcubes.cloner.agent.CopyConstructorTransformer");
        Messages messages = new Messages();
        logger.addHandler(messages);
        WeakReference<ClassLoader> loader;
        try {
            loader = loadByFailingLoader();
        }
        finally {
            logger.removeHandler(messages);
        }

        Assertions.assertEquals(1, messages.causes.size(), messages.causes.toString());
        Assertions.assertTrue(messages.causes.get(0).contains("The application is stopped."));
        for (int attempt = 0; attempt < 50 && loader.get() != null; attempt++) {
            System.gc();
            Thread.sleep(100);
        }
        Assertions.assertNull(loader.get());
    }

}
