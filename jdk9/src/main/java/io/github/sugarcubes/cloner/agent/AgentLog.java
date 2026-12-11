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

/**
 * Log of the agent on JDK 9+: {@code System.Logger}, which is {@code java.util.logging} if the module
 * {@code java.logging} is resolved and the application has set no other logger finder, otherwise the standard error
 * stream. The cloner does not require {@code java.logging}. The logger is created with the first message, not when
 * the agent starts.
 *
 * @author Maxim Butov
 */
final class AgentLog {

    /**
     * Name of the logger, the one of the class which reports most of the problems.
     */
    static final String NAME = "io.github.sugarcubes.cloner.agent.CopyConstructorTransformer";

    private AgentLog() {
    }

    /**
     * Logs a warning.
     *
     * @param message message
     */
    static void warning(String message) {
        Holder.LOGGER.log(System.Logger.Level.WARNING, message);
    }

    /**
     * Logs a warning with its cause.
     *
     * @param message message
     * @param cause cause
     */
    static void warning(String message, Throwable cause) {
        Holder.LOGGER.log(System.Logger.Level.WARNING, message, cause);
    }

    private static final class Holder {

        static final System.Logger LOGGER = System.getLogger(NAME);

    }

}
