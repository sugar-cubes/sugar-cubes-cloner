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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Records which share a component, copied by several threads of the parallel mode: the constructor of each one gets
 * the component complete, also when another thread has completed a part of it.
 */
class ParallelSharedComponentTest {

    private static final ExecutorService ONE = Executors.newFixedThreadPool(1);

    private static final ExecutorService FOUR = Executors.newFixedThreadPool(4);

    @AfterAll
    static void shutdown() {
        ONE.shutdownNow();
        FOUR.shutdownNow();
    }

    /**
     * A node which knows the number of its children.
     */
    static final class Tree {

        int count;

        List<Tree> children = new ArrayList<>();

    }

    /**
     * Reads the whole tree in its constructor.
     */
    record Checked(int id, Tree tree) {

        Checked {
            String problem = incomplete(tree);
            if (problem != null) {
                throw new IllegalStateException(problem);
            }
        }

    }

    /**
     * An object copied by its fields which holds a record.
     */
    static final class Holder {

        Checked checked;

    }

    static String incomplete(Tree root) {
        ArrayDeque<Tree> pending = new ArrayDeque<>();
        pending.add(root);
        for (Tree tree; (tree = pending.poll()) != null; ) {
            if (tree.children == null || tree.children.size() != tree.count) {
                return "A node is not complete";
            }
            pending.addAll(tree.children);
        }
        return null;
    }

    private static Tree tree(int depth) {
        Tree tree = new Tree();
        if (depth > 0) {
            for (int k = 0; k < 3; k++) {
                tree.children.add(tree(depth - 1));
            }
        }
        tree.count = tree.children.size();
        return tree;
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 4})
    void recordsSharingAComponentGetItComplete(int threads) {
        Cloner cloner = Cloners.builder().executor(threads == 1 ? ONE : FOUR).build();
        Tree shared = tree(6);
        Holder[] original = new Holder[threads == 1 ? 2 : 16];
        for (int k = 0; k < original.length; k++) {
            original[k] = new Holder();
            original[k].checked = new Checked(k, shared);
        }

        // most of the clones failed
        for (int round = 0; round < 100; round++) {
            Holder[] clone = cloner.clone(original);

            for (Holder holder : clone) {
                Assertions.assertSame(clone[0].checked.tree(), holder.checked.tree());
                Assertions.assertNull(incomplete(holder.checked.tree()));
            }
        }
    }

}
