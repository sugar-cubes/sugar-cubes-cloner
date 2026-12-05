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

import java.io.PrintWriter;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * The examples of the Javadoc of the API, as they are written there: {@link Cloners}, {@link Cloner},
 * {@link ReflectionClonerBuilder}, {@link CopyAction}, {@link UncopyableObjectException}.
 *
 * @author Maxim Butov
 */
class JavadocExamplesTest {

    static class Order {

        Long id = 1L;

        Double cachedTotal = 10.0;

        List<String> lines = new ArrayList<>(Arrays.asList("a", "b"));

        Money price = new Money(5);

        Settings settings = Settings.DEFAULT;

        DataSource dataSource = new SimpleDataSource();

        Cache cache = new Cache();

    }

    static class Money {

        private final long amount;

        Money(long amount) {
            this.amount = amount;
        }

        long amount() {
            return amount;
        }

    }

    static class Settings {

        static final Settings DEFAULT = new Settings();

        List<String> values = new ArrayList<>();

    }

    static class Cache {

        List<String> entries = new ArrayList<>(Arrays.asList("cached"));

    }

    static class Task {

        ExecutorService executor;

        Thread worker = new Thread(() -> { });

        Task(ExecutorService executor) {
            this.executor = executor;
        }

    }

    static class SimpleDataSource implements DataSource {

        @Override
        public Connection getConnection() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Connection getConnection(String username, String password) {
            throw new UnsupportedOperationException();
        }

        @Override
        public PrintWriter getLogWriter() {
            return null;
        }

        @Override
        public void setLogWriter(PrintWriter out) {
        }

        @Override
        public void setLoginTimeout(int seconds) {
        }

        @Override
        public int getLoginTimeout() {
            return 0;
        }

        @Override
        public Logger getParentLogger() {
            return Logger.getGlobal();
        }

        @Override
        public <T> T unwrap(Class<T> type) {
            throw new UnsupportedOperationException();
        }

        @Override
        public boolean isWrapperFor(Class<?> type) {
            return false;
        }

    }

    private final ExecutorService pool = Executors.newSingleThreadExecutor();

    @AfterEach
    void shutdown() {
        pool.shutdown();
    }

    @Test
    void cloners() {
        Order order = new Order();

        // --- the example of Cloners ---
        // the whole graph: shared references stay shared, cycles stay cycles
        Order clone = Cloners.clone(order);

        // a configured cloner, built once and kept: cloners are thread safe
        Cloner cloner = Cloners.builder()
            .typeAction(Predicates.subclass(DataSource.class), CopyAction.ORIGINAL)
            .fieldAction(Order.class, "cachedTotal", CopyAction.CLEAR)
            .build();
        Order copy = cloner.clone(order);
        // --- end ---

        Assertions.assertNotSame(order.lines, clone.lines);
        Assertions.assertEquals(order.lines, clone.lines);
        Assertions.assertNull(copy.cachedTotal);
        Assertions.assertSame(order.dataSource, copy.dataSource);
        Assertions.assertNotSame(order.lines, copy.lines);
    }

    @Test
    void cloner() {
        Order order = new Order();

        // --- the example of Cloner ---
        Cloner cloner = Cloners.defaults();
        Order clone = cloner.clone(order);
        // --- end ---

        Assertions.assertNotSame(order, clone);
        Assertions.assertEquals(order.lines, clone.lines);
    }

    @Test
    void builder() {
        Order order = new Order();
        Task task = new Task(pool);

        // --- the example of ReflectionClonerBuilder ---
        Cloner cloner = Cloners.builder()
            // the clone uses the same executors
            .typeAction(Predicates.subclass(ExecutorService.class), CopyAction.ORIGINAL)
            // the clone gets null in the field
            .fieldAction(Task.class, "worker", CopyAction.CLEAR)
            // the clone gets a value of its own
            .fieldValue(Order.class, "id", () -> null)
            // this very object is shared
            .singleton(Settings.DEFAULT)
            // a custom copier of a type
            .copier(Money.class, (Money original, CopyContext context) -> context.register(new Money(original.amount())))
            .build();
        // --- end ---

        Order orderClone = cloner.clone(order);
        Task taskClone = cloner.clone(task);
        Assertions.assertNull(orderClone.id);
        Assertions.assertSame(Settings.DEFAULT, orderClone.settings);
        Assertions.assertNotSame(order.price, orderClone.price);
        Assertions.assertEquals(5, orderClone.price.amount());
        Assertions.assertSame(pool, taskClone.executor);
        Assertions.assertNull(taskClone.worker);
    }

    @Test
    void copyAction() {
        Order order = new Order();

        // --- the example of CopyAction ---
        Cloner cloner = Cloners.builder()
            // the clone references the original objects of the type and its subtypes
            .typeAction(Predicates.subclass(DataSource.class), CopyAction.ORIGINAL)
            // the clone gets null for exactly this class
            .typeAction(Cache.class, CopyAction.CLEAR)
            .build();
        // --- end ---

        Order clone = cloner.clone(order);
        Assertions.assertSame(order.dataSource, clone.dataSource);
        Assertions.assertNull(clone.cache);
    }

    @Test
    void uncopyableObjectException() {
        Task task = new Task(pool);
        Assertions.assertThrows(UncopyableObjectException.class, () -> Cloners.clone(task));

        // --- the example of UncopyableObjectException ---
        Cloner cloner = Cloners.builder()
            // the clone uses the same executor
            .typeAction(Predicates.subclass(ExecutorService.class), CopyAction.ORIGINAL)
            // the clone has no thread
            .fieldAction(Task.class, "worker", CopyAction.CLEAR)
            .build();
        // --- end ---

        Task clone = cloner.clone(task);
        Assertions.assertSame(pool, clone.executor);
        Assertions.assertNull(clone.worker);
    }

}
