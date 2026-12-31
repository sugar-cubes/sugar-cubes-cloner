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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ObjectStreamClass;
import java.lang.instrument.ClassFileTransformer;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import com.acme.model.Base;
import com.acme.model.Derived;
import com.acme.model.Legacy;
import com.acme.model.Line;
import com.acme.model.OfLibrary;
import com.acme.model.Order;
import com.acme.other.LateLoaded;
import com.acme.other.Library;
import com.acme.other.Unlisted;
import io.github.sugarcubes.cloner.Cloner;
import io.github.sugarcubes.cloner.Cloners;

/**
 * The agent adds copy constructors to the classes listed in the resources of the test, the cloner uses them. The engine
 * is given by the system property {@code engine}: {@code asm} with ASM on the classpath, {@code jvm} without it.
 */
class CopyConstructorAgentTest {

    @Test
    void engineOfTheRun() {
        boolean asm = isAvailable("org.objectweb.asm.ClassWriter");
        Assertions.assertEquals(System.getProperty("engine").equals("asm"), asm);
        if (!asm) {
            Assertions.assertTrue(isAvailable("java.lang.classfile.ClassFile"), "the ClassFile API of JDK 24+");
        }
    }

    @Test
    void listedClassesGetCopyConstructors() {
        for (Class<?> type : Arrays.asList(Base.class, Base.Primitives.class, Order.class, Line.class,
            OfLibrary.class)) {
            Assertions.assertTrue(CopyConstructorChecks.hasCopyConstructor(type), type.getName());
        }
        // not listed, and listed but with a superclass without a copy constructor
        Assertions.assertFalse(CopyConstructorChecks.hasCopyConstructor(Unlisted.class));
        Assertions.assertFalse(CopyConstructorChecks.hasCopyConstructor(Derived.class));
        // the cloner and its build tools are not changed
        Assertions.assertFalse(CopyConstructorChecks.hasCopyConstructor(Cloners.class));
    }

    @Test
    void clonerUsesCopyConstructors() {
        Order order = new Order("o-1");
        order.getLines().add(new Line("tea"));
        order.getLines().add(order.getLines().get(0));
        int constructed = Base.constructed;

        Order clone = Cloners.clone(order);

        Assertions.assertEquals(constructed, Base.constructed);
        Assertions.assertNotSame(order, clone);
        Assertions.assertEquals("o-1", clone.getId());
        Assertions.assertEquals(1, clone.getVersion());
        Assertions.assertSame(clone, clone.getSelf());
        Assertions.assertNotSame(order.getLines(), clone.getLines());
        Assertions.assertEquals(2, clone.getLines().size());
        Assertions.assertNotSame(order.getLines().get(0), clone.getLines().get(0));
        Assertions.assertSame(clone.getLines().get(0), clone.getLines().get(1));
        Assertions.assertEquals("tea", clone.getLines().get(0).getProduct());
    }

    @Test
    void fieldsOfEveryType() {
        Base.Primitives original = new Base.Primitives(Arrays.asList("a", "b"));
        Cloner cloner = Cloners.builder().build();

        Base.Primitives clone = cloner.clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertEquals(original.toString(), clone.toString());
    }

    @Test
    void transientFieldsAreCopiedToo() {
        Line line = new Line("tea");
        line.setCached(7);

        Assertions.assertEquals(7, Cloners.clone(line).getCached());
    }

    /**
     * A class loader which finds resources by a class of the application, loaded when it is first needed.
     */
    static final class PluginLoader extends URLClassLoader {

        final CountDownLatch finding = new CountDownLatch(1);

        final CountDownLatch helperLoading = new CountDownLatch(1);

        PluginLoader(URL classes) {
            super(new URL[] {classes}, CopyConstructorAgentTest.class.getClassLoader());
        }

        Class<?> load(String name) throws ClassNotFoundException {
            return findClass(name);
        }

        @Override
        public Enumeration<URL> findResources(String name) throws IOException {
            finding.countDown();
            try {
                helperLoading.await(5, TimeUnit.SECONDS);
                // the other thread is in the class loading
                Thread.sleep(200);
            }
            catch (InterruptedException e) {
                throw new IOException(e);
            }
            return LateLoaded.touch(super.findResources(name));
        }

    }

    @Test
    void masksAreReadWithoutLocks() throws Exception {
        PluginLoader plugin = new PluginLoader(Unlisted.class.getProtectionDomain().getCodeSource().getLocation());
        FutureTask<Class<?>> pluginClass = new FutureTask<>(() -> plugin.load(Unlisted.class.getName()));
        FutureTask<String> helper = new FutureTask<>(() -> {
            plugin.finding.await(5, TimeUnit.SECONDS);
            plugin.helperLoading.countDown();
            return LateLoaded.touch("loaded");
        });
        for (FutureTask<?> task : Arrays.asList(pluginClass, helper)) {
            Thread thread = new Thread(task);
            thread.setDaemon(true);
            thread.start();
        }

        Assertions.assertEquals("loaded", helper.get(20, TimeUnit.SECONDS));
        Assertions.assertSame(plugin, pluginClass.get(20, TimeUnit.SECONDS).getClassLoader());
    }

    @Test
    void serialVersionIsKept() throws Exception {
        URL classes = Line.class.getProtectionDomain().getCodeSource().getLocation();
        // a loader which does not see the cloner: the agent leaves its classes as they are
        try (URLClassLoader original = new URLClassLoader(new URL[] {classes}, null)) {
            Class<?> unchanged = original.loadClass(Line.class.getName());

            Assertions.assertFalse(CopyConstructorChecks.hasCopyConstructor(unchanged));
            Assertions.assertEquals(ObjectStreamClass.lookup(unchanged).getSerialVersionUID(),
                ObjectStreamClass.lookup(Line.class).getSerialVersionUID());
        }
    }

    private static boolean isAvailable(String className) {
        try {
            Class.forName(className, false, ClassLoader.getSystemClassLoader());
            return true;
        }
        catch (ClassNotFoundException e) {
            return false;
        }
    }

    /**
     * Reads the class file of the class as it is on the classpath: without the copy constructor, which the agent adds
     * when the class is loaded.
     */
    private static byte[] classFile(Class<?> type) throws Exception {
        try (InputStream in = type.getResourceAsStream(type.getSimpleName() + ".class")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n; (n = in.read(buffer)) > 0; ) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    /**
     * Creates a transformer of the agent, as HotSwap of a debugger calls it with the new class file of a loaded
     * class.
     */
    private static ClassFileTransformer newTransformer() throws Exception {
        Class<?> transformerClass = Class.forName("io.github.sugarcubes.cloner.agent.CopyConstructorTransformer");
        Constructor<?> constructor = transformerClass.getDeclaredConstructor();
        constructor.setAccessible(true);
        ClassFileTransformer transformer = (ClassFileTransformer) constructor.newInstance();
        Field loadedBefore = transformerClass.getDeclaredField("loadedBefore");
        loadedBefore.setAccessible(true);
        loadedBefore.set(transformer, Collections.emptySet());
        return transformer;
    }

    @Test
    void redefinedClassGetsItsCopyConstructorAgain() throws Exception {
        ClassFileTransformer transformer = newTransformer();
        ClassLoader loader = Line.class.getClassLoader();

        byte[] line = transformer.transform(loader, "com/acme/model/Line", Line.class, null, classFile(Line.class));
        byte[] unlisted = transformer.transform(loader, "com/acme/other/Unlisted", Unlisted.class, null,
            classFile(Unlisted.class));

        // the redefinition may not remove the members which the loaded class has got
        Assertions.assertNotNull(line);
        Assertions.assertTrue(new String(line, StandardCharsets.ISO_8859_1)
            .contains("(Lio/github/sugarcubes/cloner/generation/CopyConstructor;Lcom/acme/model/Line;Ljava/lang/Object;)"));
        Assertions.assertNull(unlisted);
    }

    @Test
    void redefinedClassOfOlderToolsGetsNoNewFields() throws Exception {
        ClassFileTransformer transformer = newTransformer();
        ClassLoader loader = Line.class.getClassLoader();
        // the loaded class has a copy constructor and none of the static fields which come with it now
        Assertions.assertTrue(CopyConstructorChecks.hasCopyConstructor(Legacy.class) || Arrays.stream(
            Legacy.class.getDeclaredConstructors()).anyMatch(constructor -> constructor.getParameterCount() == 3));
        Assertions.assertEquals(1, Legacy.class.getDeclaredFields().length);

        // the class file of a class without the constructor stands for the class compiled again
        String redefined = new String(transformer.transform(loader, "com/acme/model/Line", Legacy.class, null,
            classFile(Line.class)), StandardCharsets.ISO_8859_1);

        // a redefinition may not add fields
        Assertions.assertTrue(redefined
            .contains("(Lio/github/sugarcubes/cloner/generation/CopyConstructors;Lcom/acme/model/Line;"));
        Assertions.assertFalse(redefined.contains("serialVersionUID"));
    }

    /**
     * An IDE compiles a class of the build tools again without them, and HotSwap redefines it: the class keeps the
     * constructor with the marker of its package.
     */
    @Test
    void redefinedClassOfTheBuildToolsKeepsItsMarker() throws Exception {
        String redefined = new String(newTransformer().transform(Line.class.getClassLoader(), "com/acme/model/Line",
            Library.class, null, classFile(Line.class)), StandardCharsets.ISO_8859_1);

        Assertions.assertTrue(redefined
            .contains("(Lcom/acme/other/$CopyConstructor;Lcom/acme/model/Line;Ljava/lang/Object;)"));
        Assertions.assertFalse(redefined.contains("generation/CopyConstructor;"));
    }

}
