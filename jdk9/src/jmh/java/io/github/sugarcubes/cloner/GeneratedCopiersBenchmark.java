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
import org.openjdk.jmh.annotations.Warmup;

import io.github.sugarcubes.cloner.model.Orders;

/**
 * Copiers by fields against generated copiers on a graph of own classes: orders, lines, products, customers.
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
public class GeneratedCopiersBenchmark {

    @Param({"large", "small"})
    private String size;

    private Cloner reflection;
    private Cloner generated;

    private Object sample;

    @Setup
    public void setup() {
        reflection = Cloners.builder().generatedCopiers(false).build();
        generated = Cloners.builder().generatedCopiers(true).build();
        sample = Orders.sample("large".equals(size) ? 1000 : 1);
    }

    @Benchmark
    public Object reflection() {
        return reflection.clone(sample);
    }

    @Benchmark
    public Object generated() {
        return generated.clone(sample);
    }

}
