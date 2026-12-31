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
package io.github.sugarcubes.cloner.platform;

import java.lang.instrument.Instrumentation;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import io.github.sugarcubes.cloner.agent.ClonerAgent;

/**
 * How a copy of the cloner asks the agent of another class loader. The real agent is asked by
 * {@code ChildFirstLoaderTest} of the project {@code tests/agent}.
 */
class AgentInstrumentationTest {

    /**
     * Knows one class by the name of the agent.
     */
    private static final class Loader extends ClassLoader {

        private final Class<?> agent;

        Loader(Class<?> agent) {
            super(null);
            this.agent = agent;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            return agent != null && AgentInstrumentation.AGENT_CLASS.equals(name) ? agent : super.loadClass(name, resolve);
        }

    }

    /**
     * The versions of the cloner in other class loaders rely on these names.
     */
    @Test
    void contractOfVersions() throws Exception {
        Assertions.assertEquals("io.github.sugarcubes.cloner.agent.ClonerAgent", ClonerAgent.class.getName());
        Assertions.assertEquals(ClonerAgent.class.getName(), AgentInstrumentation.AGENT_CLASS);
        Assertions.assertTrue(Modifier.isPublic(ClonerAgent.class.getModifiers()));
        Method method = ClonerAgent.class.getMethod("getInstrumentation");
        Assertions.assertEquals(method.getName(), AgentInstrumentation.AGENT_METHOD);
        Assertions.assertTrue(Modifier.isStatic(method.getModifiers()));
        Assertions.assertEquals(Instrumentation.class, method.getReturnType());
    }

    @Test
    void theSameCopyIsNotAsked() {
        Assertions.assertNull(AgentInstrumentation.find(ClonerAgent.class.getClassLoader()));
        Assertions.assertNull(AgentInstrumentation.get());
        Assertions.assertNull(ClonerAgent.getInstrumentation());
    }

    @Test
    void loaderWithoutCloner() {
        Assertions.assertNull(AgentInstrumentation.find(new Loader(null)));
    }

    @Test
    void agentWithoutMethod() {
        Assertions.assertNull(AgentInstrumentation.find(new Loader(String.class)));
    }

}
