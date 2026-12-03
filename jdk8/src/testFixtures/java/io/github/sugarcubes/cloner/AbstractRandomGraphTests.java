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
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Clones random graphs ({@link RandomGraphs}) by every mode, with and without generated copiers, by the toolsets of
 * the module, and compares the clones with the originals ({@link GraphShape}). A failure names the seed of the graph
 * and the path to the object.
 *
 * <p>The tests tagged {@code stress} run the concurrent code: large graphs cloned by the parallel mode on executors
 * of different sizes, and new cloners used by many threads at once, which create the copiers concurrently. A clone
 * which does not finish in time fails the test with the stacks of all threads. The task {@code stressTest} runs them,
 * the system property {@code cloner.stress.rounds} sets the number of rounds.</p>
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class AbstractRandomGraphTests {

    private static final int GRAPHS = 100;

    private static final int MAX_SIZE = 64;

    private static final int STRESS_ROUNDS = Integer.getInteger("cloner.stress.rounds", 10);

    /**
     * Seed of the first graph of the stress tests, far from the seeds of the other tests.
     */
    private static final long STRESS_SEED = 1_000_000;

    /**
     * Sizes of the large graphs of the parallel mode.
     */
    private static final int LARGE_MIN_SIZE = 200;

    private static final int LARGE_MAX_SIZE = 2000;

    /**
     * Threads of the executors of the parallel mode, 0 for the default executor.
     */
    private static final int[] EXECUTOR_THREADS = {0, 1, 2, 4, 16};

    /**
     * Threads which use the same new cloner.
     */
    private static final int CALLERS = Math.max(4, Runtime.getRuntime().availableProcessors());

    private static final long TIMEOUT_SECONDS = 60;

    /**
     * Threads which call the cloners of the stress tests, so a clone which hangs can be abandoned.
     */
    private final ExecutorService callers = Executors.newCachedThreadPool(daemonThreads("stress-caller"));

    /**
     * Large graphs by round, the same for all cloners: the clones do not change them.
     */
    private final List<Object[]> largeGraphs = new ArrayList<>();

    /**
     * Returns the toolsets to test with, by their names.
     *
     * @return toolsets
     */
    protected abstract Map<String, Supplier<Toolset>> toolsets();

    @AfterAll
    void shutdownCallers() {
        callers.shutdownNow();
    }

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

    Stream<Arguments> parallelCloners() {
        List<Arguments> cloners = new ArrayList<>();
        for (Map.Entry<String, Supplier<Toolset>> toolset : toolsets().entrySet()) {
            for (boolean generated : new boolean[] {true, false}) {
                for (int threads : EXECUTOR_THREADS) {
                    String name = String.format("%s, %s copiers, %s", toolset.getKey(),
                        generated ? "generated" : "no generated",
                        threads == 0 ? "default executor" : threads == 1 ? "1 thread" : threads + " threads");
                    ParallelCloner cloner = new ParallelCloner(
                        () -> Cloners.builder().toolset(toolset.getValue().get()).generatedCopiers(generated), threads);
                    cloners.add(Arguments.of(Named.of(name, cloner)));
                }
            }
        }
        return cloners.stream();
    }

    private static Arguments cloner(String name, Supplier<ReflectionClonerBuilder> builder) {
        return Arguments.of(Named.of(name, builder));
    }

    /**
     * Builder of a cloner of the parallel mode and the number of threads of its executor.
     */
    static final class ParallelCloner {

        final Supplier<ReflectionClonerBuilder> builder;

        final int threads;

        ParallelCloner(Supplier<ReflectionClonerBuilder> builder, int threads) {
            this.builder = builder;
            this.threads = threads;
        }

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

    @Tag("stress")
    @ParameterizedTest
    @MethodSource("parallelCloners")
    void parallelModeClonesLargeGraphs(ParallelCloner parallel) throws Exception {
        ExecutorService executor =
            parallel.threads == 0 ? null : Executors.newFixedThreadPool(parallel.threads, daemonThreads("stress-copier"));
        try {
            ReflectionClonerBuilder builder = parallel.builder.get().mode(CloningMode.PARALLEL);
            Cloner cloner = executor == null ? builder.build() : builder.executor(executor).build();
            for (int round = 0; round < STRESS_ROUNDS; round++) {
                Object[] original = largeGraph(round);
                String context = String.format("graph %d of %d objects", STRESS_SEED + round, original.length);
                Object[] clone = await(context, callers.submit(() -> cloner.clone(original)));
                GraphShape.assertSameShape(context, original, clone);
            }
        }
        finally {
            if (executor != null) {
                executor.shutdownNow();
            }
        }
    }

    @Tag("stress")
    @ParameterizedTest
    @MethodSource("cloners")
    void threadsShareNewCloner(Supplier<ReflectionClonerBuilder> builder) throws Exception {
        for (int round = 0; round < STRESS_ROUNDS; round++) {
            // a new cloner every round: the threads create its copiers concurrently
            Cloner cloner = builder.get().build();
            CyclicBarrier start = new CyclicBarrier(CALLERS);
            long sharedSeed = STRESS_SEED + round * (CALLERS + 1L);
            Object[] shared = RandomGraphs.generate(sharedSeed, 64);
            List<Future<?>> futures = new ArrayList<>();
            for (int caller = 1; caller <= CALLERS; caller++) {
                long seed = sharedSeed + caller;
                int size = 16 + (int) (seed % 240);
                Object[] own = RandomGraphs.generate(seed, size);
                futures.add(callers.submit(() -> {
                    start.await();
                    // the shared graph is cloned by all threads at once, the own one by this thread only
                    GraphShape.assertSameShape("shared graph " + sharedSeed, shared, cloner.clone(shared));
                    GraphShape.assertSameShape(String.format("graph %d of %d objects", seed, size), own,
                        cloner.clone(own));
                    return null;
                }));
            }
            for (Future<?> future : futures) {
                await("round " + round, future);
            }
        }
    }

    private Object[] largeGraph(int round) {
        while (largeGraphs.size() <= round) {
            int next = largeGraphs.size();
            int size = LARGE_MIN_SIZE + next * 7919 % (LARGE_MAX_SIZE - LARGE_MIN_SIZE + 1);
            largeGraphs.add(RandomGraphs.generate(STRESS_SEED + next, size));
        }
        return largeGraphs.get(round);
    }

    /**
     * Waits for the result of a stress test thread, fails with the stacks of all threads if it is not ready in time.
     */
    private static <T> T await(String context, Future<T> future) throws InterruptedException {
        try {
            return future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        }
        catch (ExecutionException e) {
            if (e.getCause() instanceof Error) {
                throw (Error) e.getCause();
            }
            throw new AssertionError(context, e.getCause());
        }
        catch (TimeoutException e) {
            String threads = threadDump();
            future.cancel(true);
            throw new AssertionError(String.format("%s: not finished in %d s%n%s", context, TIMEOUT_SECONDS, threads));
        }
    }

    private static String threadDump() {
        StringBuilder dump = new StringBuilder();
        for (Map.Entry<Thread, StackTraceElement[]> entry : Thread.getAllStackTraces().entrySet()) {
            Thread thread = entry.getKey();
            dump.append(String.format("%n\"%s\" %s%n", thread.getName(), thread.getState()));
            for (StackTraceElement element : entry.getValue()) {
                dump.append(String.format("    at %s%n", element));
            }
        }
        return dump.toString();
    }

    private static ThreadFactory daemonThreads(String prefix) {
        AtomicInteger count = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + "-" + count.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }

}
