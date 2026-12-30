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
package io.github.sugarcubes.cloner.platform;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * The names of private and later classes and fields of the JDK which the cloner relies on. The code skips a name which it
 * does not find, so a class renamed by a new JDK would be copied by its fields, silently and wrongly. If this test fails
 * on a new JDK, find what the class or the field has become and teach the cloner the new name.
 */
class JdkNamesTest {

    private static final int VERSION = version();

    /**
     * The JDKs, from the first to the last one, which have a name not found in all of them.
     */
    private static final Map<String, int[]> RANGES = new HashMap<>();

    static {
        RANGES.put("jdk.internal.misc.Unsafe", new int[] {9, Integer.MAX_VALUE});
        RANGES.put("java.util.ImmutableCollections$SetN$1", new int[] {9, 10});
        RANGES.put("java.util.ImmutableCollections$MapN$1$1", new int[] {9, 10});
        RANGES.put("java.util.ImmutableCollections$SetN$SetNIterator", new int[] {11, Integer.MAX_VALUE});
        RANGES.put("java.util.ImmutableCollections$MapN$MapNIterator", new int[] {11, Integer.MAX_VALUE});
        // final since JDK 22, a preview before
        RANGES.put("java.lang.foreign.Arena", new int[] {22, Integer.MAX_VALUE});
        RANGES.put("java.lang.foreign.Linker", new int[] {22, Integer.MAX_VALUE});
        RANGES.put("java.lang.foreign.MemorySegment$Scope", new int[] {22, Integer.MAX_VALUE});
        RANGES.put("java.lang.foreign.SymbolLookup", new int[] {22, Integer.MAX_VALUE});
        RANGES.put("java.lang.ScopedValue", new int[] {25, Integer.MAX_VALUE});
    }

    /**
     * Lists of prefixes of the classes of other vendors, not of names.
     */
    private static final String PREFIXES = "_PREFIXES";

    private static int version() {
        String version = System.getProperty("java.specification.version");
        return Integer.parseInt(version.startsWith("1.") ? version.substring(2) : version);
    }

    @Test
    void namesOfTypeKinds() throws Exception {
        Set<String> names = new TreeSet<>();
        for (Field field : TypeKinds8.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && Collection.class.isAssignableFrom(field.getType())
                && !field.getName().endsWith(PREFIXES)) {
                field.setAccessible(true);
                for (Object element : (Collection<?>) field.get(null)) {
                    if (element instanceof String) {
                        names.add((String) element);
                    }
                }
            }
        }
        Assertions.assertTrue(names.size() > 40, names.toString());

        List<String> missing = new ArrayList<>();
        for (String name : names) {
            int[] range = RANGES.getOrDefault(name, new int[] {0, Integer.MAX_VALUE});
            if (range[0] <= VERSION && VERSION <= range[1] && !exists(name)) {
                missing.add(name);
            }
        }
        Assertions.assertEquals(new ArrayList<>(), missing, "JDK " + VERSION + " has no such classes");
        Set<String> unknown = new HashSet<>(RANGES.keySet());
        unknown.removeAll(names);
        Assertions.assertEquals(new HashSet<>(), unknown, "ranges of names which are not used");
    }

    private static boolean exists(String name) {
        try {
            Class.forName(name, false, ClassLoader.getSystemClassLoader());
            return true;
        }
        catch (ClassNotFoundException e) {
            return false;
        }
    }

    /**
     * Fields which the engine reads: the counters of modifications of the rebuilt collections and of the maps of the
     * sets, and the number of the holds of a read-write lock.
     */
    @Test
    void fieldsReadByEngine() throws Exception {
        for (String type : new String[] {"java.util.AbstractList", "java.util.HashMap", "java.util.Hashtable",
            "java.util.IdentityHashMap", "java.util.TreeMap", "java.util.PriorityQueue"}) {
            assertField(type, "modCount", "int");
        }
        assertField("java.util.HashSet", "map", "java.util.HashMap");
        assertField("java.util.TreeSet", "m", "java.util.NavigableMap");

        Class<?> synchronizer = Class.forName("java.util.concurrent.locks.ReentrantReadWriteLock$Sync").getSuperclass();
        // JDK 25 has moved the lock to the synchronizer with a long state
        assertField(synchronizer.getName(), "state", VERSION < 25 ? "int" : "long");
    }

    private static void assertField(String type, String name, String fieldType) throws Exception {
        Field field = Class.forName(type).getDeclaredField(name);
        Assertions.assertEquals(fieldType, field.getType().getName(), field.toString());
    }

    @Test
    void lambdaClassesAreRecognized() {
        List<Object> captured = new ArrayList<>();
        Runnable lambda = captured::clear;
        Assertions.assertTrue(lambda.getClass().getName().contains("$$Lambda"), lambda.getClass().getName());
        Assertions.assertTrue(JdkPlatform.current().typeKinds().isHidden(lambda.getClass()));
    }

    @Test
    void stackTraceHiddenFromReflection() throws Exception {
        if (JdkPlatform.current().lowLevelAccess().hidesStackTraces()) {
            Assertions.assertNotNull(Throwable.class.getDeclaredMethod("getOurStackTrace"));
        }
    }

}
