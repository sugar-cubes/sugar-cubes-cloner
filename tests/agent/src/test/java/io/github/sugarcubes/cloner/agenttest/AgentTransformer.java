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

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.instrument.ClassFileTransformer;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.Collections;

/**
 * The transformer of the agent, called by a test.
 */
final class AgentTransformer {

    private AgentTransformer() {
    }

    /**
     * Reads the class file of the class as it is on the classpath: without the copy constructor, which the agent adds
     * when the class is loaded.
     */
    static byte[] classFile(Class<?> type) throws Exception {
        try (InputStream in = type.getResourceAsStream(type.getName().substring(
            type.getName().lastIndexOf('.') + 1) + ".class")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int n; (n = in.read(buffer)) > 0; ) {
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        }
    }

    /**
     * Creates a transformer of the agent, as HotSwap of a debugger calls it with the new class file of a loaded
     * class.
     */
    static ClassFileTransformer create() throws Exception {
        Class<?> transformerClass = Class.forName("io.github.sugarcubes.cloner.agent.CopyConstructorTransformer");
        Constructor<?> constructor = transformerClass.getDeclaredConstructor();
        constructor.setAccessible(true);
        ClassFileTransformer transformer = (ClassFileTransformer) constructor.newInstance();
        Field loadedBefore = transformerClass.getDeclaredField("loadedBefore");
        loadedBefore.setAccessible(true);
        loadedBefore.set(transformer, Collections.emptySet());
        return transformer;
    }

}
