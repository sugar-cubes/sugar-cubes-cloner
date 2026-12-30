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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * The cloner throws only {@link ClonerException}s, which name the type of the object that could not be copied.
 */
class FailureMessagesTest {

    record Checked(List<String> list) {

        Checked {
            if (list != null && list.getClass() == ArrayList.class && list.size() > 1) {
                throw new IllegalStateException("too many");
            }
        }

    }

    record Holder(Object value) {
    }

    static class Item {
    }

    enum Color {

        RED;

        final Object copy = Cloners.clone(new Painted());

    }

    static class Painted {

        Color color = Color.RED;

        Object next = new Item();

    }

    private static void assertFails(Cloner cloner, Object original, Class<?> type) {
        ClonerException e = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(original));
        Assertions.assertTrue(e.getMessage().contains(type.getName()), e.getMessage());
    }

    private static Object nested(Object value) {
        return new ArrayList<>(List.of(new Holder(new Holder(value))));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void clearedElement(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).typeAction(Item.class, CopyAction.CLEAR).build();
        for (Object collection : new Object[] {Set.of(new Item()), Set.of(new Item(), new Item(), new Item()),
            new ArrayDeque<>(Set.of(new Item())),
            new ConcurrentHashMap<>(Collections.singletonMap("key", new Item()))}) {
            assertFails(cloner, collection, collection.getClass());
            assertFails(cloner, nested(collection), collection.getClass());
            ClonerException e = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(collection));
            Assertions.assertTrue(e.getMessage().contains("CopyAction.CLEAR"), e.getMessage());
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void failingCopier(CloningMode mode) {
        Cloner cloner = Cloners.builder().mode(mode).copier(Item.class, (original, context) -> {
            throw new IllegalStateException("broken");
        }).build();
        assertFails(cloner, new Item(), Item.class);
        assertFails(cloner, nested(new Item()), Item.class);
        ClonerException e = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(new Item()));
        Assertions.assertEquals("broken", e.getCause().getMessage());
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void failingPolicy(CloningMode mode) {
        Predicate<Class<?>> broken = type -> {
            throw new IllegalStateException("broken");
        };
        Cloner cloner = Cloners.builder().mode(mode).typeAction(broken, CopyAction.CLEAR).build();
        ClonerException e = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(new Item()));
        Assertions.assertEquals("broken", e.getCause().getMessage());
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void cloneInConstructorOfEnum(CloningMode mode) {
        Assertions.assertNotNull(Color.RED.copy);
        Assertions.assertSame(Color.RED, Cloners.builder().mode(mode).build().clone(new Painted()).color);
    }

}
