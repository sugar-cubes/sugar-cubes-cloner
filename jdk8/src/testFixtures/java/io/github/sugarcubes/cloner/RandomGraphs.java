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
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import io.github.sugarcubes.cloner.generation.CopyConstructors;

/**
 * Random object graphs with shared references and cycles: the objects of a graph reference each other at random,
 * through mutable and final fields, copy constructors, arrays, lists and maps. The same seed gives the same graph.
 */
public final class RandomGraphs {

    private final Random random;

    private final List<Object> objects = new ArrayList<>();

    /**
     * Objects of the graph by type, for {@link #pick(Class)}: it is called when all objects are created.
     */
    private final Map<Class<?>, List<Object>> candidates = new HashMap<>();

    private RandomGraphs(long seed) {
        this.random = new Random(seed);
    }

    /**
     * Generates a graph.
     *
     * @param seed seed
     * @param size number of objects which reference each other
     * @return array of the objects of the graph
     */
    public static Object[] generate(long seed, int size) {
        return new RandomGraphs(seed).build(size);
    }

    /**
     * Enumeration: its constants must stay the same in clones.
     */
    public enum Color {

        RED,

        GREEN,

    }

    /**
     * Object with fields of all kinds.
     */
    public static class Node {

        boolean z;
        byte b;
        char c;
        short s;
        int i;
        long l;
        float f;
        double d;
        String text;
        Color color;
        Object any;
        Node next;
        Object[] array;
        List<Object> list;
        Map<String, Object> map;

    }

    /**
     * Object with final fields, the reference may lead to an object which references this one.
     */
    public static class FinalNode extends Node {

        final int id;
        final Object ref;
        final long[] longs;

        FinalNode(int id, Object ref, long[] longs) {
            this.id = id;
            this.ref = ref;
            this.longs = longs;
        }

    }

    /**
     * Object with final fields only.
     */
    public static final class Leaf {

        final double value;
        final String name;

        Leaf(double value, String name) {
            this.value = value;
            this.name = name;
        }

    }

    /**
     * Object with a copy constructor in the form the build tools generate: the clone registers itself and copies the
     * references while it is being constructed, a reference may lead back to it.
     */
    public static final class CopiedNode {

        final int id;
        final Object ref;
        Object other;

        CopiedNode(int id, Object ref) {
            this.id = id;
            this.ref = ref;
        }

        private CopiedNode(CopyConstructors marker, CopiedNode original, CopyContext context) throws Exception {
            super();
            CopyConstructors.register(context, this);
            this.id = original.id;
            this.ref = CopyConstructors.copy(context, original.ref, this, CopiedNode.class, "ref");
            this.other = CopyConstructors.copy(context, original.other, this, CopiedNode.class, "other");
        }

    }

    private Object[] build(int size) {
        Object[] root = new Object[size];
        for (int k = 0; k < size; k++) {
            root[k] = newObject();
            objects.add(root[k]);
        }
        for (Object object : objects) {
            wire(object);
        }
        return root;
    }

    private Object newObject() {
        switch (random.nextInt(10)) {
            case 0:
            case 1:
            case 2:
                return new Node();
            case 9:
                return new CopiedNode(random.nextInt(), reference());
            case 3:
                // the reference leads to an earlier object, which may reference this one later
                return new FinalNode(random.nextInt(), reference(), random.nextBoolean() ? longs() : null);
            case 4:
                return new Leaf(random.nextDouble(), text());
            case 5:
                return new Object[random.nextInt(4)];
            case 6:
                return random.nextBoolean() ? new ArrayList<>() : new LinkedList<>();
            case 7:
                return newMap();
            default:
                return ints();
        }
    }

    private Map<String, Object> newMap() {
        switch (random.nextInt(3)) {
            case 0:
                return new HashMap<>();
            case 1:
                return new LinkedHashMap<>();
            default:
                return new TreeMap<>();
        }
    }

    @SuppressWarnings("unchecked")
    private void wire(Object object) {
        if (object instanceof Node) {
            wireNode((Node) object);
        }
        else if (object instanceof CopiedNode) {
            ((CopiedNode) object).other = reference();
        }
        else if (object instanceof Object[]) {
            Object[] array = (Object[]) object;
            for (int k = 0; k < array.length; k++) {
                array[k] = reference();
            }
        }
        else if (object instanceof List) {
            List<Object> list = (List<Object>) object;
            for (int k = random.nextInt(4); k > 0; k--) {
                list.add(reference());
            }
        }
        else if (object instanceof Map) {
            Map<String, Object> map = (Map<String, Object>) object;
            for (int k = random.nextInt(4); k > 0; k--) {
                map.put("k" + random.nextInt(8), reference());
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void wireNode(Node node) {
        node.z = random.nextBoolean();
        node.b = (byte) random.nextInt();
        node.c = (char) random.nextInt();
        node.s = (short) random.nextInt();
        node.i = random.nextInt();
        node.l = random.nextLong();
        node.f = random.nextFloat();
        node.d = random.nextDouble();
        node.text = random.nextBoolean() ? text() : null;
        node.color = random.nextBoolean() ? Color.values()[random.nextInt(Color.values().length)] : null;
        node.any = reference();
        node.next = pick(Node.class);
        node.array = pick(Object[].class);
        node.list = pick(List.class);
        node.map = pick(Map.class);
    }

    /**
     * Returns a reference: null, a value or an object of the graph.
     */
    private Object reference() {
        switch (random.nextInt(8)) {
            case 0:
                return null;
            case 1:
                return text();
            case 2:
                return random.nextInt(100);
            case 3:
                return Color.GREEN;
            default:
                return objects.isEmpty() ? null : objects.get(random.nextInt(objects.size()));
        }
    }

    /**
     * Returns an object of the graph of the type or null.
     */
    private <T> T pick(Class<T> type) {
        List<Object> objects = candidates.computeIfAbsent(type, key -> {
            List<Object> instances = new ArrayList<>();
            for (Object object : this.objects) {
                if (type.isInstance(object)) {
                    instances.add(object);
                }
            }
            return instances;
        });
        return objects.isEmpty() || random.nextInt(4) == 0 ? null : type.cast(objects.get(random.nextInt(objects.size())));
    }

    private String text() {
        return Integer.toString(random.nextInt(1000), 36);
    }

    private int[] ints() {
        int[] ints = new int[random.nextInt(4)];
        for (int k = 0; k < ints.length; k++) {
            ints[k] = random.nextInt();
        }
        return ints;
    }

    private long[] longs() {
        long[] longs = new long[random.nextInt(4)];
        for (int k = 0; k < longs.length; k++) {
            longs[k] = random.nextLong();
        }
        return longs;
    }

}
