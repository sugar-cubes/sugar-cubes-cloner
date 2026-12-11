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
package io.github.sugarcubes.cloner.engine;

import java.lang.ref.WeakReference;

import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * What a context of one thread knows about the types of the copied objects: the copier of the type and in which copy
 * its constants were registered. A graph has few types and many objects: a lookup here, by the identity of the class
 * in a small open table, is cheaper than one in the caches of the copier provider for every object. A reused cloner
 * lends the table to its copies, see {@link TypeTables}. Not thread safe.
 *
 * @author Maxim Butov
 */
@HotPath("the copier of every copied object is looked up")
final class TypeTable {

    /**
     * What is known about a type.
     */
    static final class Entry {

        final Class<?> type;

        /**
         * Copier of every object of the type, {@code null} if not known yet.
         */
        ObjectCopier<?> copier;

        /**
         * The provider chooses the copier of each object (an object policy).
         */
        boolean perObject;

        /**
         * The last copy which met the type: the copier is chosen in the first one, the constants are registered in
         * every one.
         */
        long seenIn;

        /**
         * The last copy which registered the constants of the type.
         */
        long constantsIn;

        /**
         * Constants of the type, {@code null} if not asked yet or not kept by the provider: the table belongs to one
         * cloner, whose provider gives the same constants in every copy once it keeps them.
         */
        Object[] constants;

        Entry(Class<?> type) {
            this.type = type;
        }

    }

    /**
     * Enough for the types of a small graph without growing.
     */
    private static final int INITIAL_CAPACITY = 32;

    private Entry[] entries = new Entry[INITIAL_CAPACITY];

    private int size;

    /**
     * Number of the current copy, starts at 1: an entry not met yet has 0.
     */
    private long copy;

    /**
     * Weak reference to this table, kept by {@link TypeTables} between the copies, created once.
     */
    private final WeakReference<TypeTable> reference = new WeakReference<>(this);

    /**
     * Starts a copy which uses the table.
     *
     * @return number of the copy
     */
    long startCopy() {
        return ++copy;
    }

    /**
     * Returns the weak reference to this table.
     *
     * @return reference
     */
    WeakReference<TypeTable> reference() {
        return reference;
    }

    /**
     * Returns the entry of the type, creates it if needed.
     *
     * @param type type
     * @return entry
     */
    Entry get(Class<?> type) {
        Entry[] entries = this.entries;
        int mask = entries.length - 1;
        int i = System.identityHashCode(type) & mask;
        while (true) {
            Entry entry = entries[i];
            if (entry == null) {
                return insert(i, type);
            }
            if (entry.type == type) {
                return entry;
            }
            i = (i + 1) & mask;
        }
    }

    private Entry insert(int index, Class<?> type) {
        Entry entry = new Entry(type);
        // at most half full
        if (++size * 2 > entries.length) {
            Entry[] old = entries;
            entries = new Entry[old.length * 2];
            for (Entry e : old) {
                if (e != null) {
                    place(e);
                }
            }
            place(entry);
        }
        else {
            entries[index] = entry;
        }
        return entry;
    }

    private void place(Entry entry) {
        int mask = entries.length - 1;
        int i = System.identityHashCode(entry.type) & mask;
        while (entries[i] != null) {
            i = (i + 1) & mask;
        }
        entries[i] = entry;
    }

}
