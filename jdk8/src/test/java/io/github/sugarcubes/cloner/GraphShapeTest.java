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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.opentest4j.AssertionFailedError;

/**
 * {@link GraphShape} finds the defects of clones, which {@link AbstractRandomGraphTests} relies on.
 */
class GraphShapeTest {

    private static RandomGraphs.Node node(int i) {
        RandomGraphs.Node node = new RandomGraphs.Node();
        node.i = i;
        return node;
    }

    private static void assertFails(String problem, Object original, Object clone) {
        AssertionFailedError error = Assertions.assertThrows(AssertionFailedError.class,
            () -> GraphShape.assertSameShape("test", original, clone));
        Assertions.assertTrue(error.getMessage().contains(problem), error.getMessage());
    }

    @Test
    void sameShapePasses() {
        RandomGraphs.Node original = node(1);
        original.next = original;
        original.array = new Object[] {original, "text", RandomGraphs.Color.RED};
        RandomGraphs.Node clone = node(1);
        clone.next = clone;
        clone.array = new Object[] {clone, "text", RandomGraphs.Color.RED};

        GraphShape.assertSameShape("test", original, clone);
    }

    @Test
    void sharedReferenceMustStayShared() {
        RandomGraphs.Node shared = node(1);
        Object[] original = {shared, shared};

        assertFails("root[0]: another clone of an object referenced twice", original,
            new Object[] {node(1), node(1)});
    }

    @Test
    void twoOriginalsMustNotShareClone() {
        RandomGraphs.Node clone = node(1);

        assertFails("the same clone of two originals", new Object[] {node(1), node(1)}, new Object[] {clone, clone});
    }

    @Test
    void cloneMustNotBeOriginal() {
        RandomGraphs.Node node = node(1);

        assertFails("root[0]: the original instead of a clone", new Object[] {node}, new Object[] {node});
    }

    @Test
    void valuesMustBeEqual() {
        assertFails("root.i: another value", node(1), node(2));
        List<Object> original = new ArrayList<>(Arrays.asList("a", "b"));
        assertFails("root[1]: another value", original, new ArrayList<>(Arrays.asList("a", "c")));
    }

}
