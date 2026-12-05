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
package io.github.sugarcubes.cloner.util;

import java.util.AbstractCollection;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Tests of {@link TypeCache}.
 *
 * @author Maxim Butov
 */
class TypeCacheTest {

    @ParameterizedTest
    @EnumSource(TypeCache.Kind.class)
    void valueIsComputedOnce(TypeCache.Kind kind) {
        AtomicInteger computed = new AtomicInteger();
        TypeCache<String> cache = kind.create(type -> {
            computed.incrementAndGet();
            return type.getSimpleName();
        });
        Assertions.assertNull(cache.getIfPresent(ArrayList.class));
        String value = cache.get(ArrayList.class);
        Assertions.assertEquals("ArrayList", value);
        Assertions.assertSame(value, cache.get(ArrayList.class));
        Assertions.assertSame(value, cache.getIfPresent(ArrayList.class));
        Assertions.assertEquals(1, computed.get());
    }

    @ParameterizedTest
    @EnumSource(TypeCache.Kind.class)
    void valueIsComputedOnceByConcurrentThreads(TypeCache.Kind kind) throws Exception {
        AtomicInteger computed = new AtomicInteger();
        TypeCache<Object> cache = kind.create(type -> {
            computed.incrementAndGet();
            try {
                Thread.sleep(100);
            }
            catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return new Object();
        });
        int threads = 8;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        try {
            List<Future<Object>> values = new ArrayList<>();
            for (int k = 0; k < threads; k++) {
                values.add(executor.submit(() -> {
                    start.await();
                    return cache.get(ArrayList.class);
                }));
            }
            start.countDown();
            for (Future<Object> value : values) {
                Assertions.assertSame(values.get(0).get(), value.get());
            }
            Assertions.assertEquals(1, computed.get());
        }
        finally {
            executor.shutdownNow();
        }
    }

    @ParameterizedTest
    @EnumSource(TypeCache.Kind.class)
    void computedValueIsNotReplaced(TypeCache.Kind kind) {
        TypeCache<String> cache = kind.create(Class::getSimpleName);
        cache.putIfAbsent(List.class, "put");
        cache.putIfAbsent(List.class, "again");
        Assertions.assertEquals("put", cache.get(List.class));
    }

    @ParameterizedTest
    @EnumSource(TypeCache.Kind.class)
    void valueIsComputedFromValueOfSuperClass(TypeCache.Kind kind) {
        // as copiers by fields: the value of the super class is got first, the computation only reads it
        TypeCache<Integer>[] cache = new TypeCache[1];
        cache[0] = kind.create(type -> type.getSuperclass() == null ? 0 : cache[0].getIfPresent(type.getSuperclass()) + 1);
        for (Class<?> type : Arrays.asList(Object.class, AbstractCollection.class, AbstractList.class, ArrayList.class)) {
            cache[0].get(type);
        }
        Assertions.assertEquals(3, cache[0].get(ArrayList.class));
    }

}
