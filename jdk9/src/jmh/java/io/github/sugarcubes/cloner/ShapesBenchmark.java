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
import java.util.concurrent.TimeUnit;

import org.objenesis.strategy.StdInstantiatorStrategy;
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
import org.openjdk.jmh.annotations.Warmup;

import com.esotericsoftware.kryo.Kryo;
import com.esotericsoftware.kryo.util.DefaultInstantiatorStrategy;

import org.apache.fory.Fory;

/**
 * Compares the cloners on graphs of one shape each, to see where a library is faster: many small objects with
 * primitive fields, a linked list, a binary tree, a hash map, arrays of primitives, an array of objects.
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
public class ShapesBenchmark {

    /**
     * {@code pojos} - 20000 objects of 10 primitive fields and 2 strings in a list; {@code linked} - a linked list of
     * 2000 nodes (recursive cloners go as deep); {@code tree} - a binary tree of 16383 nodes; {@code map} - a hash
     * map of 10000 strings to small objects; {@code arrays} - 10 arrays of 100000 ints; {@code objectArray} - an array
     * of 20000 small objects.
     */
    @Param({"pojos", "linked", "tree", "map", "arrays", "objectArray"})
    private String shape;

    private Cloner cloner;
    private Kryo kryo;
    private com.rits.cloning.Cloner cloning;
    private Fory fory;

    private Object graph;

    public static class Pojo {

        int a;
        long b;
        double c;
        float d;
        short e;
        byte f;
        boolean g;
        char h;
        int i;
        long j;
        String name;
        String description;

        Pojo(int k) {
            a = k;
            b = k * 3L;
            c = k * 0.5;
            d = k;
            e = (short) k;
            f = (byte) k;
            g = k % 2 == 0;
            h = (char) ('a' + k % 26);
            i = -k;
            j = k * 7L;
            name = "name" + k;
            description = "description" + k % 100;
        }

    }

    public static class Node {

        int value;
        Node next;

        Node(int value, Node next) {
            this.value = value;
            this.next = next;
        }

    }

    public static class TreeNode {

        int value;
        TreeNode left;
        TreeNode right;

        TreeNode(int value, TreeNode left, TreeNode right) {
            this.value = value;
            this.left = left;
            this.right = right;
        }

    }

    public static class Value {

        int count;
        String label;

        Value(int count, String label) {
            this.count = count;
            this.label = label;
        }

    }

    private static TreeNode tree(int depth, int[] counter) {
        if (depth == 0) {
            return null;
        }
        return new TreeNode(counter[0]++, tree(depth - 1, counter), tree(depth - 1, counter));
    }

    @Setup
    public void setup() {
        cloner = Cloners.builder().build();
        kryo = new Kryo();
        kryo.setRegistrationRequired(false);
        kryo.setReferences(true);
        kryo.setInstantiatorStrategy(new DefaultInstantiatorStrategy(new StdInstantiatorStrategy()));
        cloning = new com.rits.cloning.Cloner();
        fory = Fory.builder().withXlang(false).requireClassRegistration(false).withRefCopy(true).build();
        switch (shape) {
            case "pojos": {
                List<Pojo> list = new ArrayList<>();
                for (int k = 0; k < 20000; k++) {
                    list.add(new Pojo(k));
                }
                graph = list;
                break;
            }
            case "linked": {
                Node head = null;
                for (int k = 0; k < 2000; k++) {
                    head = new Node(k, head);
                }
                graph = head;
                break;
            }
            case "tree":
                graph = tree(14, new int[1]);
                break;
            case "map": {
                Map<String, Value> map = new HashMap<>();
                for (int k = 0; k < 10000; k++) {
                    map.put("key" + k, new Value(k, "label" + k % 50));
                }
                graph = map;
                break;
            }
            case "arrays": {
                int[][] arrays = new int[10][];
                for (int k = 0; k < arrays.length; k++) {
                    arrays[k] = new int[100000];
                }
                graph = arrays;
                break;
            }
            case "objectArray": {
                Value[] values = new Value[20000];
                for (int k = 0; k < values.length; k++) {
                    values[k] = new Value(k, "label" + k % 50);
                }
                graph = values;
                break;
            }
            default:
                throw new IllegalArgumentException(shape);
        }
    }

    @Benchmark
    public Object sugarCubes() {
        return cloner.clone(graph);
    }

    @Benchmark
    public Object kryo() {
        return kryo.copy(graph);
    }

    @Benchmark
    public Object cloning() {
        return cloning.deepClone(graph);
    }

    @Benchmark
    public Object fory() {
        return fory.copy(graph);
    }

}
