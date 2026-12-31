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

/**
 * The instrumentation which the cloner agent has got from the JVM: the agent stores it, the module opener of the
 * platform uses it, so the platform does not depend on the agent.
 *
 * <p>The JVM loads the agent by the system class loader. An application whose class loader takes its own classes first,
 * as a web application with the cloner in {@code WEB-INF/lib}, has another copy of this class, which nobody has
 * initialized: that copy asks the agent.</p>
 *
 * @author Maxim Butov
 */
public final class AgentInstrumentation {

    /**
     * Name of the agent class and of its method which gives the instrumentation to the other copies of the cloner, maybe
     * of other versions: cannot be changed.
     */
    static final String AGENT_CLASS = "io.github.sugarcubes.cloner.agent.ClonerAgent";

    static final String AGENT_METHOD = "getInstrumentation";

    private static volatile Instrumentation instrumentation;

    /**
     * Stores the instrumentation, the first one if the agent is started more than once.
     *
     * @param instrumentation instrumentation
     */
    public static synchronized void initialize(Instrumentation instrumentation) {
        if (AgentInstrumentation.instrumentation == null) {
            AgentInstrumentation.instrumentation = instrumentation;
        }
    }

    /**
     * Returns the instrumentation, of the agent of the system class loader if this copy of the cloner has none.
     *
     * @return the instrumentation, or {@code null} if the agent is not started
     */
    public static Instrumentation get() {
        if (instrumentation == null) {
            Instrumentation found = find(ClassLoader.getSystemClassLoader());
            // not found is not remembered: the agent may be loaded into the running JVM later
            if (found != null) {
                initialize(found);
            }
        }
        return instrumentation;
    }

    /**
     * Asks the agent of another copy of the cloner. Whatever that copy is, a failure means that there is no agent: the
     * cloner has other mechanisms.
     *
     * @param loader class loader of the agent
     * @return the instrumentation, or {@code null} if the class loader has no started agent, or has this very copy
     */
    static Instrumentation find(ClassLoader loader) {
        try {
            Class<?> agent = Class.forName(AGENT_CLASS, false, loader);
            if (agent.getClassLoader() == AgentInstrumentation.class.getClassLoader()) {
                return null;
            }
            return (Instrumentation) agent.getMethod(AGENT_METHOD).invoke(null);
        }
        catch (ReflectiveOperationException | LinkageError | SecurityException e) {
            // no cloner there, or its module does not export the agent
            return null;
        }
    }

    private AgentInstrumentation() {
    }

}
