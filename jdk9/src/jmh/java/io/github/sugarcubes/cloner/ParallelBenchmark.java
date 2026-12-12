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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.TearDown;
import org.openjdk.jmh.annotations.Warmup;

/**
 * The parallel mode against the sequential one: graphs of small objects, graphs with shared objects and cycles, where
 * the threads wait for each other, and large graphs.
 *
 * @author Maxim Butov
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Fork(value = 2)
@Warmup(iterations = 3, time = 2, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 2, timeUnit = TimeUnit.SECONDS)
@SuppressWarnings("checkstyle:all")
public class ParallelBenchmark {

    /**
     * {@code tree} - a binary tree of 16383 nodes; {@code map} - a hash map of 10000 strings to small objects;
     * {@code pojos} - 20000 objects of 10 primitive fields and 2 strings in a list; {@code shared} - 5000 holders
     * which refer to two of 50 shared trees of 63 nodes; {@code cycles} - 500 rings of 20 holders, each holder refers
     * to another ring; {@code largeArrays} - 64 holders of an array of 262144 ints (64 MB); {@code largeLists} - 256
     * holders of a list of 1000 objects of {@code pojos}.
     */
    @Param({"tree", "map", "pojos", "shared", "cycles", "largeArrays", "largeLists"})
    private String shape;

    /**
     * {@code sequential} - the sequential mode; {@code forkJoin} - the parallel mode with the common pool;
     * {@code pool2}, {@code pool4} - the parallel mode with a fixed pool of 2 or 4 threads.
     */
    @Param({"sequential", "forkJoin", "pool2", "pool4"})
    private String mode;

    private ExecutorService executor;
    private Cloner cloner;

    private Object graph;

    public static class Holder {

        Object first;
        Object second;
        Holder next;

    }

    private static ShapesBenchmark.TreeNode tree(int depth, int[] counter) {
        if (depth == 0) {
            return null;
        }
        return new ShapesBenchmark.TreeNode(counter[0]++, tree(depth - 1, counter), tree(depth - 1, counter));
    }

    @Setup
    public void setup() {
        switch (mode) {
            case "sequential":
                cloner = Cloners.builder().mode(CloningMode.SEQUENTIAL).build();
                break;
            case "forkJoin":
                cloner = Cloners.builder().mode(CloningMode.PARALLEL).build();
                break;
            case "pool2":
                executor = Executors.newFixedThreadPool(2);
                cloner = Cloners.builder().executor(executor).build();
                break;
            case "pool4":
                executor = Executors.newFixedThreadPool(4);
                cloner = Cloners.builder().executor(executor).build();
                break;
            default:
                throw new IllegalArgumentException(mode);
        }
        switch (shape) {
            case "tree":
                graph = tree(14, new int[1]);
                break;
            case "map": {
                Map<String, ShapesBenchmark.Value> map = new HashMap<>();
                for (int k = 0; k < 10000; k++) {
                    map.put("key" + k, new ShapesBenchmark.Value(k, "label" + k % 50));
                }
                graph = map;
                break;
            }
            case "pojos":
                graph = pojos(0, 20000);
                break;
            case "shared": {
                ShapesBenchmark.TreeNode[] trees = new ShapesBenchmark.TreeNode[50];
                for (int k = 0; k < trees.length; k++) {
                    trees[k] = tree(6, new int[1]);
                }
                List<Holder> list = new ArrayList<>();
                for (int k = 0; k < 5000; k++) {
                    Holder holder = new Holder();
                    holder.first = trees[k % 50];
                    holder.second = trees[(k * 7 + 3) % 50];
                    list.add(holder);
                }
                graph = list;
                break;
            }
            case "cycles": {
                Holder[] rings = new Holder[500];
                for (int r = 0; r < rings.length; r++) {
                    Holder head = new Holder();
                    Holder last = head;
                    for (int k = 1; k < 20; k++) {
                        last.next = new Holder();
                        last = last.next;
                    }
                    last.next = head;
                    rings[r] = head;
                }
                List<Holder> list = new ArrayList<>();
                for (int r = 0; r < rings.length; r++) {
                    Holder holder = rings[r];
                    for (int k = 0; k < 20; k++) {
                        holder.first = rings[(r + k + 1) % rings.length];
                        holder.second = new int[] {r, k};
                        holder = holder.next;
                    }
                    list.add(rings[r]);
                }
                graph = list;
                break;
            }
            case "largeArrays": {
                List<Holder> list = new ArrayList<>();
                for (int k = 0; k < 64; k++) {
                    Holder holder = new Holder();
                    holder.first = new int[262144];
                    list.add(holder);
                }
                graph = list;
                break;
            }
            case "largeLists": {
                List<Holder> list = new ArrayList<>();
                for (int k = 0; k < 256; k++) {
                    Holder holder = new Holder();
                    holder.first = pojos(k * 1000, 1000);
                    list.add(holder);
                }
                graph = list;
                break;
            }
            default:
                throw new IllegalArgumentException(shape);
        }
    }

    private static List<ShapesBenchmark.Pojo> pojos(int first, int count) {
        List<ShapesBenchmark.Pojo> list = new ArrayList<>();
        for (int k = first; k < first + count; k++) {
            list.add(new ShapesBenchmark.Pojo(k));
        }
        return list;
    }

    @TearDown
    public void tearDown() {
        if (executor != null) {
            executor.shutdownNow();
        }
    }

    @Benchmark
    public Object sugarCubes() {
        return cloner.clone(graph);
    }

}
