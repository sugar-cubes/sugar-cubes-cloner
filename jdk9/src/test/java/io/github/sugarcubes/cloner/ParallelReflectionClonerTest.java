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
package io.github.sugarcubes.cloner;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ParallelReflectionClonerTest extends AbstractClonerTests {

    static final class Node {

        Node left;

        Node right;

        static Node tree(int depth) {
            Node node = new Node();
            if (depth > 0) {
                node.left = tree(depth - 1);
                node.right = tree(depth - 1);
            }
            return node;
        }

    }

    public ParallelReflectionClonerTest() {
        super(Cloners.builder().mode(CloningMode.PARALLEL).build());
    }

    @Test
    void interruptedCloneFails() {
        ExecutorService executor = Executors.newFixedThreadPool(4);
        try {
            Cloner cloner = Cloners.builder().executor(executor).build();
            Node original = Node.tree(12);
            Thread.currentThread().interrupt();

            ClonerException exception = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(original));

            Assertions.assertTrue(Thread.currentThread().isInterrupted());
            Assertions.assertInstanceOf(InterruptedException.class, exception.getCause());
        }
        finally {
            Thread.interrupted();
            executor.shutdown();
        }
    }

}
