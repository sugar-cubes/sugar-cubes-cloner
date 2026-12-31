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
package io.github.sugarcubes.cloner.enhancement;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Copy constructors of loaded classes, which got them from the build tools or from the agent.
 *
 * @author Maxim Butov
 */
public final class LoadedCopyConstructors {

    private LoadedCopyConstructors() {
    }

    /**
     * Finds the copy constructor of a loaded class, e.g. added by the agent when it was loaded.
     *
     * @param type loaded class
     * @return internal name of the marker of the copy constructor, empty if the class has none
     */
    public static Optional<String> markerOf(Class<?> type) {
        String name = internalName(type);
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            // the classes of the parameters by name: this package does not depend on the engine
            String descriptor = Arrays.stream(constructor.getParameterTypes())
                .map(parameter -> String.format("L%s;", internalName(parameter)))
                .collect(Collectors.joining("", "(", ")V"));
            String marker = CopyConstructorNames.markerOf(name, descriptor);
            if (marker != null) {
                return Optional.of(marker);
            }
        }
        return Optional.empty();
    }

    /**
     * Returns the descriptors of all copy constructors which a class may have, from the agent or from the build tools:
     * a class whose constructors cannot be listed, since a class of their parameters is absent, is asked for each.
     *
     * @param className internal name of the class
     * @return descriptors by internal names of the markers
     */
    public static Map<String, String> possibleDescriptors(String className) {
        return CopyConstructorNames.possibleMarkers(className).collect(Collectors.toMap(marker -> marker,
            marker -> CopyConstructorNames.descriptor(marker, className)));
    }

    private static String internalName(Class<?> type) {
        return type.getName().replace('.', '/');
    }

}
