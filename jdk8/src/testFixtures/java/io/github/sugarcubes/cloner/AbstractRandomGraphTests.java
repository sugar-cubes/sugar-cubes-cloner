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
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Clones random graphs ({@link RandomGraphs}) by every mode, with and without generated copiers, by the toolsets of
 * the module, and compares the clones with the originals ({@link GraphShape}). A failure names the seed of the graph
 * and the path to the object.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class AbstractRandomGraphTests {

    private static final int GRAPHS = 100;

    private static final int MAX_SIZE = 64;

    /**
     * Returns the toolsets to test with, by their names.
     *
     * @return toolsets
     */
    protected abstract Map<String, Supplier<Toolset>> toolsets();

    Stream<Arguments> cloners() {
        List<Arguments> cloners = new ArrayList<>();
        for (Map.Entry<String, Supplier<Toolset>> toolset : toolsets().entrySet()) {
            for (boolean generated : new boolean[] {true, false}) {
                String name = String.format("%s, %s copiers", toolset.getKey(), generated ? "generated" : "no generated");
                Supplier<ReflectionClonerBuilder> builder =
                    () -> Cloners.builder().toolset(toolset.getValue().get()).generatedCopiers(generated);
                cloners.add(cloner(name + ", depth first",
                    () -> builder.get().mode(CloningMode.SEQUENTIAL).traversalAlgorithm(TraversalAlgorithm.DEPTH_FIRST)));
                cloners.add(cloner(name + ", breadth first",
                    () -> builder.get().mode(CloningMode.SEQUENTIAL).traversalAlgorithm(TraversalAlgorithm.BREADTH_FIRST)));
                cloners.add(cloner(name + ", recursive", () -> builder.get().mode(CloningMode.RECURSIVE)));
                cloners.add(cloner(name + ", parallel", () -> builder.get().mode(CloningMode.PARALLEL)));
            }
        }
        return cloners.stream();
    }

    private static Arguments cloner(String name, Supplier<ReflectionClonerBuilder> builder) {
        return Arguments.of(Named.of(name, builder));
    }

    @ParameterizedTest
    @MethodSource("cloners")
    void clonesKeepTheShapeOfGraphs(Supplier<ReflectionClonerBuilder> builder) {
        // one cloner for all graphs: its copiers are cached
        Cloner cloner = builder.get().build();
        for (int seed = 0; seed < GRAPHS; seed++) {
            int size = 1 + seed % MAX_SIZE;
            Object[] original = RandomGraphs.generate(seed, size);
            String context = String.format("graph %d of %d objects", seed, size);
            Object[] clone = Assertions.assertDoesNotThrow(() -> cloner.clone(original), context);
            GraphShape.assertSameShape(context, original, clone);
            // the original is not changed
            GraphShape.assertSameShape(context + " (original)", RandomGraphs.generate(seed, size), original);
        }
    }

}
