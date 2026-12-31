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

import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.github.sugarcubes.cloner.Cloners;
import io.github.sugarcubes.cloner.agent.ClonerAgent;

/**
 * The cloner of an application whose class loader takes its own classes first, as the class loader of a web application
 * with the cloner in {@code WEB-INF/lib}: another copy than that of the agent. Run on a JVM which denies {@code Unsafe}
 * and the mutation of final fields, so that only the agent opens the packages of the JDK. The system property
 * {@code withAgent} tells whether the JVM is started with the agent.
 */
class ChildFirstLoaderTest {

    private static final boolean WITH_AGENT = Boolean.getBoolean("withAgent");

    /**
     * Class loader which looks for a class in its own jars before its parent.
     */
    private static final class ChildFirstLoader extends URLClassLoader {

        ChildFirstLoader() {
            super(new URL[] {jarOf(Cloners.class), jarOf(ChildFirstLoaderTest.class)},
                ClassLoader.getSystemClassLoader());
        }

        private static URL jarOf(Class<?> type) {
            return type.getProtectionDomain().getCodeSource().getLocation();
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null && name.startsWith("io.github.sugarcubes.")) {
                    loaded = findClass(name);
                }
                return loaded != null ? loaded : super.loadClass(name, resolve);
            }
        }

    }

    private static Object call(ClassLoader loader, String method) throws Exception {
        Class<?> application = loader.loadClass(ChildFirstApplication.class.getName());
        Assertions.assertNotSame(ChildFirstApplication.class, application);
        try {
            return application.getMethod(method).invoke(null);
        }
        catch (InvocationTargetException e) {
            throw e.getCause() instanceof Exception ? (Exception) e.getCause() : e;
        }
    }

    @Test
    void copyOfApplicationUsesTheAgent() throws Exception {
        try (ChildFirstLoader loader = new ChildFirstLoader()) {
            Assertions.assertSame(loader, call(loader, "loaderOfCloner"));
            String toolset = (String) call(loader, "defaultToolset");
            Assertions.assertTrue(toolset.contains(WITH_AGENT ? "moduleOpening=INSTRUMENTATION" : "moduleOpening=NONE"),
                toolset);
            if (WITH_AGENT) {
                Assertions.assertTrue(toolset.contains("fieldAccess=[REFLECTION, VAR_HANDLE]"), toolset);
                Assertions.assertEquals("cloned", call(loader, "cloneOrder"));
            }
            else {
                Exception e = Assertions.assertThrows(Exception.class, () -> call(loader, "cloneOrder"));
                Assertions.assertTrue(e.getMessage().contains("-javaagent"), e.getMessage());
            }
        }
    }

    /**
     * The copies of two applications do not disturb each other, nor the copy of the agent.
     */
    @Test
    void copiesOfSeveralApplications() throws Exception {
        if (!WITH_AGENT) {
            return;
        }
        try (ChildFirstLoader first = new ChildFirstLoader(); ChildFirstLoader second = new ChildFirstLoader()) {
            Assertions.assertEquals("cloned", call(first, "cloneOrder"));
            Assertions.assertEquals("cloned", call(second, "cloneOrder"));
            Assertions.assertEquals("cloned", ChildFirstApplication.cloneOrder());
        }
    }

    @Test
    void copyOfTheAgentDoesNotAskItself() {
        Assertions.assertEquals(WITH_AGENT, ClonerAgent.getInstrumentation() != null);
    }

}
