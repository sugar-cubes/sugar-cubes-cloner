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

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;
import io.github.sugarcubes.cloner.spi.FieldAdapter;

/**
 * Copier of the table of an {@code ObjectOutputStream} with the numbers of the objects written before, which it writes
 * again as references back. The table hashes the objects by identity, and the clones have other identity hash codes, so
 * after the whole graph is copied the clones are put into the buckets again. Otherwise the stream would write an object
 * for the second time, as another one.
 *
 * @param <T> type of the table
 * @author Maxim Butov
 */
final class HandleTableCopier<T> extends TwoPhaseObjectCopier<T> {

    /**
     * Name of the class of the tables.
     */
    static final String TABLE = "java.io.ObjectOutputStream$HandleTable";

    private static final String SIZE = "size";
    private static final String SPINE = "spine";
    private static final String NEXT = "next";
    private static final String OBJECTS = "objs";

    /**
     * Names of the fields of the table which the copier reads.
     */
    static final List<String> FIELDS = Collections.unmodifiableList(Arrays.asList(SIZE, SPINE, NEXT, OBJECTS));

    private final TwoPhaseObjectCopier<T> copier;

    /**
     * Number of the objects.
     */
    private final FieldAdapter size;

    /**
     * The first number of every bucket, -1 if it is empty.
     */
    private final FieldAdapter spine;

    /**
     * The next number in the bucket by the number of an object.
     */
    private final FieldAdapter next;

    /**
     * The objects by their numbers.
     */
    private final FieldAdapter objects;

    /**
     * Creates the copier.
     *
     * @param copier copier of the table by its fields
     * @param fields adapters of the {@link #FIELDS} by name
     */
    HandleTableCopier(TwoPhaseObjectCopier<T> copier, Map<String, FieldAdapter> fields) {
        this.copier = copier;
        this.size = fields.get(SIZE);
        this.spine = fields.get(SPINE);
        this.next = fields.get(NEXT);
        this.objects = fields.get(OBJECTS);
    }

    @Override
    public T allocate(T original) throws Exception {
        return copier.allocate(original);
    }

    @Override
    public void deepCopy(T original, T clone, CopyContext context) throws Exception {
        copier.deepCopy(original, clone, context);
        context.afterCopy(() -> {
            // the arrays are shared in the shallow mode, and the objects in them too
            if (spine.<Object>getObject(original) != spine.getObject(clone)) {
                rehash(clone);
            }
            return null;
        });
    }

    private void rehash(T table) throws Exception {
        int[] first = spine.getObject(table);
        int[] following = next.getObject(table);
        Object[] written = objects.getObject(table);
        Arrays.fill(first, -1);
        for (int number = 0; number < size.getInt(table); number++) {
            int bucket = (System.identityHashCode(written[number]) & Integer.MAX_VALUE) % first.length;
            following[number] = first[bucket];
            first[bucket] = number;
        }
    }

}
