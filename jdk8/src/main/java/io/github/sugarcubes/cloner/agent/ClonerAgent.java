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

import java.lang.instrument.Instrumentation;

import io.github.sugarcubes.cloner.platform.AgentInstrumentation;

/**
 * Java agent which gives access to {@link Instrumentation} for the cloner, needed for
 * {@link io.github.sugarcubes.cloner.ModuleOpening#INSTRUMENTATION}. Start the JVM with
 * {@code -javaagent:<cloner jar>} or load the agent into a running JVM with the Attach API. Started with the JVM, it
 * also adds copy constructors to the classes listed in the resources {@code META-INF/sugar-cubes-cloner/copy-constructors}
 * when they are loaded, see {@link CopyConstructorTransformer}.
 *
 * @author Maxim Butov
 */
public final class ClonerAgent {

    /**
     * Agent entry point when the JVM starts with {@code -javaagent}.
     *
     * @param agentArgs agent arguments, not used
     * @param instrumentation instrumentation
     */
    public static void premain(String agentArgs, Instrumentation instrumentation) {
        initialize(instrumentation);
        // loaded into a running JVM, the agent could not add constructors to the classes loaded before
        CopyConstructorTransformer.install(instrumentation);
    }

    /**
     * Agent entry point when the agent is loaded into a running JVM.
     *
     * @param agentArgs agent arguments, not used
     * @param instrumentation instrumentation
     */
    public static void agentmain(String agentArgs, Instrumentation instrumentation) {
        initialize(instrumentation);
    }

    private static void initialize(Instrumentation instrumentation) {
        AgentInstrumentation.initialize(instrumentation);
    }

    /**
     * Returns the instrumentation which the JVM has given to the agent. A contract between versions: the copies of the
     * cloner in other class loaders, which may be older or newer than the agent, call this method by its name, see
     * {@link AgentInstrumentation}.
     *
     * @return the instrumentation, or {@code null} if the agent is not started
     */
    public static Instrumentation getInstrumentation() {
        return AgentInstrumentation.get();
    }

    private ClonerAgent() {
    }

}
