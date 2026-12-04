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

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;

/**
 * Compares a clone with its original: the clone has the same values, its objects are new ones of the same classes,
 * and its references have the same shape, an object referenced twice in the original is the same clone, cycles are
 * kept. Knows the objects of {@link RandomGraphs}: their classes, arrays, lists and maps with string keys, and values
 * (strings, boxed primitives, enumeration constants), which are compared by equality.
 */
public final class GraphShape {

    private final String context;

    /**
     * Clones of the visited originals.
     */
    private final Map<Object, Object> clones = new IdentityHashMap<>();

    /**
     * Originals of the visited clones: two originals must not get the same clone.
     */
    private final Map<Object, Object> originals = new IdentityHashMap<>();

    private final Deque<Pair> pairs = new ArrayDeque<>();

    private GraphShape(String context) {
        this.context = context;
    }

    /**
     * Asserts that the clone has the shape and the values of the original.
     *
     * @param context description of the graph for the messages
     * @param original original
     * @param clone clone
     */
    public static void assertSameShape(String context, Object original, Object clone) {
        GraphShape shape = new GraphShape(context);
        shape.pairs.push(new Pair("root", original, clone));
        while (!shape.pairs.isEmpty()) {
            shape.compare(shape.pairs.pop());
        }
    }

    private static final class Pair {

        final String path;
        final Object original;
        final Object clone;

        Pair(String path, Object original, Object clone) {
            this.path = path;
            this.original = original;
            this.clone = clone;
        }

    }

    private String message(String path, String problem) {
        return String.format("%s, %s: %s", context, path, problem);
    }

    private void compare(Pair pair) {
        Object original = pair.original;
        Object clone = pair.clone;
        String path = pair.path;
        if (original == null || isValue(original)) {
            Assertions.assertEquals(original, clone, message(path, "another value"));
            if (original instanceof Enum) {
                Assertions.assertSame(original, clone, message(path, "another enumeration constant"));
            }
            return;
        }
        if (original.getClass().isArray() && Array.getLength(original) == 0) {
            // a clone shares empty arrays, another graph has its own ones
            Assertions.assertSame(original.getClass(), classOf(clone), message(path, "another empty array"));
            Assertions.assertEquals(0, Array.getLength(clone), message(path, "another empty array"));
            return;
        }
        Assertions.assertNotNull(clone, message(path, "no clone"));
        Assertions.assertNotSame(original, clone, message(path, "the original instead of a clone"));
        Assertions.assertSame(original.getClass(), clone.getClass(), message(path, "a clone of another class"));
        Object known = clones.get(original);
        if (known != null) {
            Assertions.assertSame(known, clone, message(path, "another clone of an object referenced twice"));
            return;
        }
        Object another = originals.get(clone);
        if (another != null) {
            Assertions.fail(message(path, "the same clone of two originals"));
        }
        clones.put(original, clone);
        originals.put(clone, original);
        if (original.getClass().isArray()) {
            compareArrays(path, original, clone);
        }
        else if (original instanceof List) {
            compareLists(path, (List<?>) original, (List<?>) clone);
        }
        else if (original instanceof Map) {
            compareMaps(path, (Map<?, ?>) original, (Map<?, ?>) clone);
        }
        else {
            compareFields(path, original, clone);
        }
    }

    private static Class<?> classOf(Object object) {
        return object == null ? null : object.getClass();
    }

    private static boolean isValue(Object object) {
        return object instanceof String || object instanceof Number || object instanceof Boolean
            || object instanceof Character || object instanceof Enum;
    }

    private void compareArrays(String path, Object original, Object clone) {
        int length = Array.getLength(original);
        Assertions.assertEquals(length, Array.getLength(clone), message(path, "another length"));
        for (int k = 0; k < length; k++) {
            pairs.push(new Pair(path + "[" + k + "]", Array.get(original, k), Array.get(clone, k)));
        }
    }

    private void compareLists(String path, List<?> original, List<?> clone) {
        Assertions.assertEquals(original.size(), clone.size(), message(path, "another size"));
        for (int k = 0; k < original.size(); k++) {
            pairs.push(new Pair(path + "[" + k + "]", original.get(k), clone.get(k)));
        }
    }

    private void compareMaps(String path, Map<?, ?> original, Map<?, ?> clone) {
        // ordered maps keep the order, the keys of the hash maps are strings with the same hash codes
        if (original instanceof HashMap && !(original instanceof LinkedHashMap)) {
            Assertions.assertEquals(original.keySet(), clone.keySet(), message(path, "other keys"));
        }
        else {
            Assertions.assertEquals(new ArrayList<>(original.keySet()), new ArrayList<>(clone.keySet()),
                message(path, "other keys or another order"));
        }
        for (Map.Entry<?, ?> entry : original.entrySet()) {
            pairs.push(new Pair(path + "[" + entry.getKey() + "]", entry.getValue(), clone.get(entry.getKey())));
        }
    }

    private void compareFields(String path, Object original, Object clone) {
        Assertions.assertSame(RandomGraphs.class, original.getClass().getEnclosingClass(),
            message(path, "an unknown class " + original.getClass().getName()));
        for (Class<?> type = original.getClass(); type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())) {
                    continue;
                }
                field.setAccessible(true);
                Object originalValue = get(field, original);
                Object cloneValue = get(field, clone);
                if (field.getType().isPrimitive()) {
                    Assertions.assertEquals(originalValue, cloneValue, message(path + "." + field.getName(),
                        "another value"));
                }
                else {
                    pairs.push(new Pair(path + "." + field.getName(), originalValue, cloneValue));
                }
            }
        }
    }

    private static Object get(Field field, Object object) {
        try {
            return field.get(object);
        }
        catch (IllegalAccessException e) {
            throw new AssertionError(e);
        }
    }

}
