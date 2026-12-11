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

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Log of the agent: {@code java.util.logging} on JDK 8, {@code System.Logger} on JDK 9+, where the module
 * {@code java.logging} may be absent. The logger is created with the first message, not when the agent starts.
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
        Holder.LOGGER.warning(message);
    }

    /**
     * Logs a warning with its cause.
     *
     * @param message message
     * @param cause cause
     */
    static void warning(String message, Throwable cause) {
        Holder.LOGGER.log(Level.WARNING, message, cause);
    }

    private static final class Holder {

        static final Logger LOGGER = Logger.getLogger(NAME);

    }

}
