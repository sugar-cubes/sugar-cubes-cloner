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
import java.util.concurrent.atomic.AtomicReference;

/**
 * The table of types of a cloner, lent to its copies: a reused cloner chooses the copiers of the types of a graph
 * once, not in every copy. A copy takes the table; a concurrent copy finds none and builds a table of its own. Between
 * the copies the table is referenced weakly: it keeps no class, so class loaders are unloaded.
 *
 * @author Maxim Butov
 */
final class TypeTables {

    private final AtomicReference<WeakReference<TypeTable>> spare = new AtomicReference<>();

    /**
     * Lends the table to a copy, creates one if the table is lent to another copy or has been collected.
     *
     * @return table, for the copy only
     */
    TypeTable lend() {
        WeakReference<TypeTable> reference = spare.getAndSet(null);
        TypeTable table = reference != null ? reference.get() : null;
        return table != null ? table : new TypeTable();
    }

    /**
     * Takes the table back after the copy.
     *
     * @param table table lent by {@link #lend()}
     */
    void giveBack(TypeTable table) {
        spare.set(table.reference());
    }

}
