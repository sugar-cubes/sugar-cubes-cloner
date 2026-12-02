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

import java.lang.reflect.Constructor;
import java.util.Arrays;

/**
 * Checks of copy constructors.
 */
final class CopyConstructorChecks {

    private static final String MARKER = "io.github.sugarcubes.cloner.generation.CopyConstructors";

    static boolean hasCopyConstructor(Class<?> type) {
        return Arrays.stream(type.getDeclaredConstructors()).anyMatch(CopyConstructorChecks::isCopyConstructor);
    }

    private static boolean isCopyConstructor(Constructor<?> constructor) {
        Class<?>[] parameters = constructor.getParameterTypes();
        return parameters.length == 3 && parameters[0].getName().equals(MARKER)
            && parameters[1] == constructor.getDeclaringClass() && constructor.isSynthetic();
    }

    private CopyConstructorChecks() {
    }

}
