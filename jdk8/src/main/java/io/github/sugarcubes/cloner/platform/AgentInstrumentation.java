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
 * @author Maxim Butov
 */
public final class AgentInstrumentation {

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
     * Returns the instrumentation.
     *
     * @return the instrumentation, or {@code null} if the agent is not started
     */
    public static Instrumentation get() {
        return instrumentation;
    }

    private AgentInstrumentation() {
    }

}
