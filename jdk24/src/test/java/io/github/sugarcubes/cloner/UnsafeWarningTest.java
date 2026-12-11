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
package io.github.sugarcubes.cloner;

import java.io.File;
import java.io.IOException;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Since JDK 24 the JVM warns about the first access to memory by {@code sun.misc.Unsafe}: a cloner with a toolset
 * without {@code Unsafe} does not cause the warning. Every case runs in a JVM of its own, the warning is printed
 * once.
 */
class UnsafeWarningTest {

    /**
     * A class copied by its fields.
     */
    public static class Order {

        private final String id = "o-1";

        private int total = 5;

        private final List<String> lines = new ArrayList<>(List.of("tea"));

    }

    /**
     * Loads the class of the order itself: a class of another class loader, in another unnamed module than the
     * cloner, for which a generated copier needs the trusted lookup.
     */
    static final class OwnOrders extends URLClassLoader {

        OwnOrders() throws MalformedURLException {
            super(classpath(), UnsafeWarningTest.class.getClassLoader());
        }

        private static URL[] classpath() throws MalformedURLException {
            List<URL> urls = new ArrayList<>();
            for (String path : System.getProperty("java.class.path").split(File.pathSeparator)) {
                urls.add(new File(path).toURI().toURL());
            }
            return urls.toArray(new URL[0]);
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.equals(Order.class.getName())) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                return loaded != null ? loaded : findClass(name);
            }
        }

    }

    /**
     * The program of the child JVM: clones an order of the classpath and an order of another class loader.
     */
    public static final class Main {

        private Main() {
        }

        /**
         * Runs the program.
         *
         * @param args the name of the toolset
         * @throws Exception if something fails
         */
        public static void main(String[] args) throws Exception {
            Toolset toolset = "reflection".equals(args[0]) ? Toolsets.reflection() : Toolsets.defaults();
            Cloner cloner = Cloners.builder().toolset(toolset).build();
            Order order = new Order();
            Order clone = cloner.clone(order);
            if (clone == order || clone.lines == order.lines || clone.total != order.total) {
                throw new IllegalStateException("not a clone");
            }
            try (OwnOrders loader = new OwnOrders()) {
                Object other = loader.loadClass(Order.class.getName()).getConstructor().newInstance();
                if (other.getClass() == Order.class || cloner.clone(other) == other) {
                    throw new IllegalStateException("not a clone of a class of another class loader");
                }
            }
            System.out.println("cloned");
        }

    }

    private static String run(String toolset) throws IOException, InterruptedException {
        Process process = new ProcessBuilder(
            new File(System.getProperty("java.home"), "bin/java").getPath(),
            "-cp", System.getProperty("java.class.path"), Main.class.getName(), toolset)
            .redirectErrorStream(true)
            .start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        Assertions.assertTrue(process.waitFor(60, TimeUnit.SECONDS), output);
        Assertions.assertEquals(0, process.exitValue(), output);
        Assertions.assertTrue(output.contains("cloned"), output);
        return output;
    }

    @Test
    void toolsetWithoutUnsafeCausesNoWarning() throws Exception {
        String output = run("reflection");

        Assertions.assertFalse(output.contains("sun.misc.Unsafe"), output);
    }

    @Test
    void defaultToolsetIsTheOneWhichWarns() throws Exception {
        // the check of the test itself: the JVM does warn when Unsafe is used
        String output = run("defaults");

        Assertions.assertTrue(output.contains("sun.misc.Unsafe"), output);
    }

}
