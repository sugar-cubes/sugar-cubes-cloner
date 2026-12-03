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

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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

import io.github.sugarcubes.cloner.model.Orders;

/**
 * The modes of the cloner and other libraries: Kryo and Cloning (kk) with reference tracking, Java serialization as the
 * baseline.
 *
 * @author Maxim Butov
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Fork(value = 2)
@Warmup(iterations = 3, time = 3, timeUnit = TimeUnit.SECONDS)
@Measurement(iterations = 5, time = 3, timeUnit = TimeUnit.SECONDS)
@SuppressWarnings("checkstyle:all")
public class ClonersBenchmark {

    /**
     * Sample graph: {@code orders} - 1000 orders of own classes with 10 lines each ({@link Orders}); {@code jdk} -
     * a large random graph of JDK types (collections, maps, arrays, boxed values, dates, see
     * {@code TestObjectFactory}); {@code small} - a small one of them, it shows the cost per call.
     */
    @Param({"orders", "jdk", "small"})
    private String sample;

    private Cloner depthFirst;
    private Cloner breadthFirst;
    private Cloner recursive;
    private Cloner parallel;
    private Kryo kryo;
    private com.rits.cloning.Cloner kk;

    private Object graph;

    @Setup
    public void setup() {
        depthFirst = Cloners.builder().build();
        breadthFirst = Cloners.builder().traversalAlgorithm(TraversalAlgorithm.BREADTH_FIRST).build();
        recursive = Cloners.builder().mode(CloningMode.RECURSIVE).build();
        parallel = Cloners.builder().mode(CloningMode.PARALLEL).build();
        kryo = new Kryo();
        kryo.setRegistrationRequired(false);
        // shared objects and cycles as the cloner keeps them, objects without constructors without arguments
        kryo.setReferences(true);
        kryo.setInstantiatorStrategy(new DefaultInstantiatorStrategy(new StdInstantiatorStrategy()));
        kk = new com.rits.cloning.Cloner();

        // the same graph in every fork and run
        TestObjectFactory.seed(42);
        switch (sample) {
            case "orders":
                graph = Orders.sample(1000);
                break;
            case "jdk":
                graph = Stream.generate(() -> TestObjectFactory.randomObject(10, 6)).limit(10)
                    .collect(Collectors.toList());
                break;
            case "small":
                graph = TestObjectFactory.randomObject(4, 3);
                break;
            default:
                throw new IllegalArgumentException(sample);
        }
    }

    @Benchmark
    public Object serialization() throws IOException, ClassNotFoundException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(graph);
        }
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            return in.readObject();
        }
    }

    /**
     * The default cloner: sequential, depth first, generated copiers.
     */
    @Benchmark
    public Object depthFirst() {
        return depthFirst.clone(graph);
    }

    @Benchmark
    public Object breadthFirst() {
        return breadthFirst.clone(graph);
    }

    @Benchmark
    public Object recursive() {
        return recursive.clone(graph);
    }

    @Benchmark
    public Object parallel() {
        return parallel.clone(graph);
    }

    @Benchmark
    public Object kryo() {
        return kryo.copy(graph);
    }

    @Benchmark
    public Object kk() {
        return kk.deepClone(graph);
    }

}
