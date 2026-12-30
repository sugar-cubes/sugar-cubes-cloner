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

import java.io.ByteArrayOutputStream;
import java.io.FileDescriptor;
import java.lang.ref.WeakReference;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;

import javax.sql.PooledConnection;
import javax.sql.rowset.CachedRowSet;
import javax.sql.rowset.RowSetProvider;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class UncopyableObjectTest {

    static class Task {

        String name = "task";

        Thread worker = Thread.currentThread();

    }

    static class Job {

        List<Task> tasks = new ArrayList<>(Collections.singletonList(new Task()));

    }

    static class Node {

        Node next;

        Object value;

    }

    static class Service {

        static final Thread DEFAULT = new Thread("default");

        Thread thread = DEFAULT;

    }

    static class Resources {

        Object resource;

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();

        ThreadLocal<String> local = new ThreadLocal<>();

        Resources(Object resource) {
            this.resource = resource;
            buffer.write(42);
        }

    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void threadFailsByDefault(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).build();

        UncopyableObjectException error = Assertions.assertThrows(UncopyableObjectException.class,
            () -> cloner.clone(new Job()));

        Assertions.assertEquals(Thread.class, error.getType());
        Assertions.assertTrue(error.getMessage().startsWith("Cannot copy java.lang.Thread in " + Task.class.getName()),
            error.getMessage());
        Assertions.assertTrue(error.getMessage().contains("CopyAction.ORIGINAL"), error.getMessage());
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void futuresFailByDefault(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).build();
        CompletableFuture<String> pending = new CompletableFuture<>();
        List<Object> futures = Arrays.asList(pending, pending.thenApply(String::length),
            CompletableFuture.completedFuture("done"), new FutureTask<>(() -> "task"));

        for (Object future : futures) {
            UncopyableObjectException error = Assertions.assertThrows(UncopyableObjectException.class,
                () -> cloner.clone(new Object[] {future}), future.getClass().getName());
            Assertions.assertSame(future.getClass(), error.getType());
            Assertions.assertTrue(error.getMessage().contains("futures are not copied"), error.getMessage());
        }
        Object[] shared = Cloners.builder().mode(mode).typeAction(Predicates.subclass(Future.class), CopyAction.ORIGINAL)
            .build().clone(new Object[] {pending});
        Assertions.assertSame(pending, shared[0]);
    }

    private static <T> T jdbcObject(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            throw new UnsupportedOperationException(method.getName());
        }));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void databaseConnectionsFailByDefault(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).build();
        List<Object> objects = Arrays.asList(jdbcObject(Connection.class), jdbcObject(PreparedStatement.class),
            jdbcObject(ResultSet.class), jdbcObject(PooledConnection.class));

        for (Object object : objects) {
            UncopyableObjectException error = Assertions.assertThrows(UncopyableObjectException.class,
                () -> cloner.clone(new Object[] {object}), object.getClass().getName());
            Assertions.assertSame(object.getClass(), error.getType());
            Assertions.assertTrue(error.getMessage().contains("database connections"), error.getMessage());
        }
    }

    @Test
    void disconnectedRowSetIsCopied() throws SQLException {
        CachedRowSet original = RowSetProvider.newFactory().createCachedRowSet();
        original.setCommand("select 1");

        CachedRowSet clone = Cloners.builder().build().clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertEquals("select 1", clone.getCommand());
    }

    @Test
    void holdersAreListedInRecursiveMode() {
        Cloner cloner = Cloners.builder().mode(CloningMode.RECURSIVE).build();

        UncopyableObjectException error = Assertions.assertThrows(UncopyableObjectException.class,
            () -> cloner.clone(new Job()));

        Assertions.assertTrue(error.getMessage().startsWith(String.format("Cannot copy java.lang.Thread in %s in %s in %s",
            Task.class.getName(), ArrayList.class.getName(), Job.class.getName())), error.getMessage());
    }

    @Test
    void repeatedHoldersAreCollapsed() {
        Node head = new Node();
        Node node = head;
        for (int k = 0; k < 100; k++) {
            node.next = new Node();
            node = node.next;
        }
        node.value = Thread.currentThread();
        Cloner cloner = Cloners.builder().mode(CloningMode.RECURSIVE).build();

        UncopyableObjectException error = Assertions.assertThrows(UncopyableObjectException.class,
            () -> cloner.clone(head));

        Assertions.assertTrue(error.getMessage().startsWith("Cannot copy java.lang.Thread in " + Node.class.getName()
            + ": "), error.getMessage());
    }

    @Test
    void typeActionShares() {
        Task original = new Task();

        Task clone = Cloners.builder().typeAction(Thread.class, CopyAction.ORIGINAL).build().clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertSame(original.worker, clone.worker);
    }

    @Test
    void fieldActionNulls() {
        Task clone = Cloners.builder().fieldAction(Task.class, "worker", CopyAction.CLEAR).build().clone(new Task());

        Assertions.assertNull(clone.worker);
        Assertions.assertEquals("task", clone.name);
    }

    @Test
    void objectActionShares() {
        Task original = new Task();

        Task clone = Cloners.builder().objectAction(original.worker, CopyAction.ORIGINAL).build().clone(original);

        Assertions.assertSame(original.worker, clone.worker);
    }

    static final Thread SHARED = new Thread("shared");

    private static Object[] cloneShared(ReflectionClonerBuilder builder) {
        return builder.build().clone(new Object[] {SHARED, Collections.singletonList(SHARED), SHARED});
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void singletonsAreShared(CloningMode mode) {
        for (ReflectionClonerBuilder builder : Arrays.asList(
            Cloners.builder().singleton(SHARED),
            Cloners.builder().singleton(UncopyableObjectTest.class, "SHARED"),
            Cloners.builder().constants(UncopyableObjectTest.class))) {
            Object[] clone = cloneShared(builder.mode(mode));

            Assertions.assertSame(SHARED, clone[0]);
            Assertions.assertEquals(Collections.singletonList(SHARED), clone[1]);
            Assertions.assertSame(SHARED, clone[2]);
            Assertions.assertSame(SHARED, builder.build().clone(SHARED));
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void singletonOfFieldHasPriorityOverClearedType(CloningMode mode) {
        Object[] clone = cloneShared(Cloners.builder().mode(mode).typeAction(Thread.class, CopyAction.CLEAR)
            .singleton(UncopyableObjectTest.class, "SHARED"));

        Assertions.assertSame(SHARED, clone[0]);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void predefinedCloneIsGiven(CloningMode mode) {
        Thread other = new Thread("other");
        Cloner cloner = Cloners.builder().mode(mode).clone(SHARED, other).build();

        Assertions.assertSame(other, cloner.clone(new Object[] {SHARED})[0]);
        Assertions.assertSame(other, cloner.clone(SHARED));
        Assertions.assertThrows(UncopyableObjectException.class, () -> cloner.clone(new Task()));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constantOfClassIsShared(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).build();
        Service own = new Service();
        own.thread = new Thread("own");

        Assertions.assertSame(Service.DEFAULT, cloner.clone(new Service()).thread);
        UncopyableObjectException error =
            Assertions.assertThrows(UncopyableObjectException.class, () -> cloner.clone(own));
        Assertions.assertTrue(error.getMessage().startsWith("Cannot copy java.lang.Thread in "
            + Service.class.getName() + ": "), error.getMessage());
    }

    @Test
    void shallowModeDoesNotCopy() {
        Cloner cloner = Cloners.builder().shallow(Thread.class).build();

        Assertions.assertThrows(UncopyableObjectException.class, () -> cloner.clone(new Task()));
    }

    @Test
    void nullValueIsFine() {
        Task original = new Task();
        original.worker = null;

        Assertions.assertNull(Cloners.clone(original).worker);
    }

    @Test
    void resourcesFailByDefault() {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            for (Object resource : new Object[] {FileDescriptor.in, new WeakReference<>(new Object()), executor}) {
                UncopyableObjectException error = Assertions.assertThrows(UncopyableObjectException.class,
                    () -> Cloners.clone(new Resources(resource)));

                Assertions.assertTrue(error.getType().isInstance(resource), error.getMessage());
            }
        }
        finally {
            executor.shutdown();
        }
    }

    @Test
    void streamsInMemoryAreCopiedAndThreadLocalsShared() {
        Resources original = new Resources("text");
        original.local.set("value");

        Resources clone = Cloners.clone(original);

        Assertions.assertNotSame(original.buffer, clone.buffer);
        Assertions.assertArrayEquals(original.buffer.toByteArray(), clone.buffer.toByteArray());
        Assertions.assertSame(original.local, clone.local);
        Assertions.assertEquals("value", clone.local.get());
    }

}
