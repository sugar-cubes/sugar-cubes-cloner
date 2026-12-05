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

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DynamicContainer;
import org.junit.jupiter.api.DynamicNode;
import org.junit.jupiter.api.DynamicTest;

/**
 * A catalogue of objects of the JDK grouped by sections, each with the expected outcome of cloning: copied, shared or
 * uncopyable. Every object is cloned in every mode from a new original, a copy is compared with the original by
 * {@code equals()} (when its class has one) and checked by its behaviour.
 *
 * @author Maxim Butov
 */
final class JdkZoo {

    /**
     * Creates an original.
     *
     * @param <T> type of the object
     */
    @FunctionalInterface
    interface Source<T> {

        T create() throws Exception;

    }

    /**
     * Checks the behaviour of a copy.
     *
     * @param <T> type of the object
     */
    @FunctionalInterface
    interface Check<T> {

        void verify(T clone, T original) throws Exception;

    }

    /**
     * Frees the resources of an original.
     *
     * @param <T> type of the object
     */
    @FunctionalInterface
    interface Closer<T> {

        void close(T original) throws Exception;

    }

    enum Outcome {

        COPIED, SHARED, UNCOPYABLE

    }

    /**
     * An object of the catalogue.
     *
     * @param <T> type of the object
     */
    static final class Entry<T> {

        final String name;
        final Outcome outcome;
        final Source<T> source;
        final Check<T> check;
        final boolean equal;
        final Closer<T> closer;

        Entry(String name, Outcome outcome, Source<T> source, Check<T> check, boolean equal, Closer<T> closer) {
            this.name = name;
            this.outcome = outcome;
            this.source = source;
            this.check = check;
            this.equal = equal;
            this.closer = closer;
        }

        void verify(Map<CloningMode, Cloner> cloners) throws Exception {
            for (Map.Entry<CloningMode, Cloner> mode : cloners.entrySet()) {
                T original = source.create();
                try {
                    verify(mode.getKey(), mode.getValue(), original);
                }
                finally {
                    close(original);
                }
            }
        }

        void close(T original) throws Exception {
            if (closer != null) {
                closer.close(original);
            }
        }

        @SuppressWarnings("unchecked")
        void closeObject(Object original) throws Exception {
            close((T) original);
        }

        private void verify(CloningMode mode, Cloner cloner, T original) throws Exception {
            switch (outcome) {
                case UNCOPYABLE ->
                    Assertions.assertThrows(UncopyableObjectException.class, () -> cloner.clone(original),
                        mode::toString);
                case SHARED -> Assertions.assertSame(original, cloner.clone(original), mode::toString);
                case COPIED -> {
                    T clone = cloner.clone(original);
                    Assertions.assertNotSame(original, clone, mode::toString);
                    Assertions.assertSame(original.getClass(), clone.getClass(), mode::toString);
                    if (equal && hasEquals(original)) {
                        Assertions.assertEquals(original, clone, mode::toString);
                    }
                    if (check != null) {
                        check.verify(clone, original);
                    }
                }
            }
        }

        private static boolean hasEquals(Object object) throws NoSuchMethodException {
            Method equals = object.getClass().getMethod("equals", Object.class);
            return equals.getDeclaringClass() != Object.class;
        }

    }

    private final Map<String, List<Entry<?>>> sections = new LinkedHashMap<>();
    private List<Entry<?>> section;

    void section(String name) {
        section = new ArrayList<>();
        sections.put(name, section);
    }

    <T> void copied(String name, Source<T> source) {
        copied(name, source, null);
    }

    <T> void copied(String name, Source<T> source, Check<T> check) {
        add(new Entry<>(name, Outcome.COPIED, source, check, true, null));
    }

    /**
     * Adds an object copied whose copy is not compared by {@code equals()}: the method compares identities of the
     * contents or fails.
     */
    <T> void copiedWithoutEquals(String name, Source<T> source, Check<T> check) {
        add(new Entry<>(name, Outcome.COPIED, source, check, false, null));
    }

    <T> void shared(String name, Source<T> source) {
        shared(name, source, null);
    }

    <T> void shared(String name, Source<T> source, Closer<T> closer) {
        add(new Entry<>(name, Outcome.SHARED, source, null, true, closer));
    }

    <T> void uncopyable(String name, Source<T> source) {
        uncopyable(name, source, null);
    }

    <T> void uncopyable(String name, Source<T> source, Closer<T> closer) {
        add(new Entry<>(name, Outcome.UNCOPYABLE, source, null, true, closer));
    }

    /**
     * Adds an object whose outcome depends on the JDK: copied and checked, or uncopyable.
     */
    <T> void copiedIf(boolean copied, String name, Source<T> source, Check<T> check) {
        add(new Entry<>(name, copied ? Outcome.COPIED : Outcome.UNCOPYABLE, source, check, true, null));
    }

    private void add(Entry<?> entry) {
        section.add(entry);
    }

    /**
     * Returns the tests of the objects, a container per section.
     */
    List<DynamicNode> tests(Map<CloningMode, Cloner> cloners) {
        List<DynamicNode> containers = new ArrayList<>();
        sections.forEach((name, entries) -> containers.add(DynamicContainer.dynamicContainer(name,
            entries.stream().map(entry -> DynamicTest.dynamicTest(entry.name, () -> entry.verify(cloners))))));
        return containers;
    }

    /**
     * Clones the copied and shared objects together, in one graph, and checks which of them the clone shares.
     */
    void verifyTogether(CloningMode mode, Cloner cloner) throws Exception {
        List<Entry<?>> entries = sections.values().stream()
            .flatMap(List::stream)
            .filter(entry -> entry.outcome != Outcome.UNCOPYABLE)
            .toList();
        Map<String, Object> originals = new LinkedHashMap<>();
        try {
            for (Entry<?> entry : entries) {
                originals.put(entry.name, entry.source.create());
            }
            Map<String, Object> clones = cloner.clone(originals);
            for (Entry<?> entry : entries) {
                Object original = originals.get(entry.name);
                Object clone = clones.get(entry.name);
                String message = String.format("%s in %s", entry.name, mode);
                if (entry.outcome == Outcome.SHARED) {
                    Assertions.assertSame(original, clone, message);
                }
                else {
                    Assertions.assertNotSame(original, clone, message);
                    Assertions.assertSame(original.getClass(), clone.getClass(), message);
                }
            }
        }
        finally {
            for (Entry<?> entry : entries) {
                if (originals.containsKey(entry.name)) {
                    entry.closeObject(originals.get(entry.name));
                }
            }
        }
    }

    static Map<CloningMode, Cloner> cloners() {
        Map<CloningMode, Cloner> cloners = new EnumMap<>(CloningMode.class);
        for (CloningMode mode : CloningMode.values()) {
            cloners.put(mode, Cloners.builder().mode(mode).build());
        }
        return cloners;
    }

}
