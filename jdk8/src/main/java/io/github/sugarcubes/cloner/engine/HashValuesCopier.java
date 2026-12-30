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

import java.util.Collection;
import java.util.Map;
import java.util.function.Supplier;

import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;
import io.github.sugarcubes.cloner.spi.ValuesModel;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Chooses the copier of an immutable set or map created from its elements (e.g. {@code Set.of}, {@code Map.of}). If
 * hash codes of all keys are known at once, the collection is created anew from copied elements by
 * {@link ValuesCopier}; otherwise it is copied by fields, keeping the hash codes of the original keys, which are right
 * for keys hashed by their state. A key hashed by its state may hold objects hashed by identity (a list of them): then
 * its hash code changes, and after the whole graph is copied the collection is created from its elements again and
 * the fields of the new one are moved into the clone, which the graph already references.
 *
 * @param <T> collection type
 * @author Maxim Butov
 */
public class HashValuesCopier<T> extends ChoosingCopier<T> {

    private final ValuesCopier<T> values;

    private final Supplier<TwoPhaseObjectCopier<T>> fields;

    /**
     * Copier of the fields as they are, which moves the fields of a collection created anew into the clone.
     */
    private final Supplier<TwoPhaseObjectCopier<T>> sameFields;

    private final ValuesModel<T> model;

    private final boolean shallow;

    private final TwoPhaseObjectCopier<T> checkedFields = new TwoPhaseObjectCopier<T>() {

        @Override
        public T allocate(T original) throws Exception {
            return fields.get().allocate(original);
        }

        @Override
        public void deepCopy(T original, T clone, CopyContext context) throws Exception {
            fields.get().deepCopy(original, clone, context);
            context.afterCopy(() -> {
                rebuildIfKeysNotFound(clone, context);
                return null;
            });
        }

    };

    /**
     * Creates the copier.
     *
     * @param model low-level model of the collection
     * @param fields copier of the collection fields, needed only for keys hashed by their state
     * @param sameFields copier of the fields as they are, in shallow mode
     * @param shallow shallow mode: keys are the original ones
     */
    public HashValuesCopier(ValuesModel<T> model, Supplier<TwoPhaseObjectCopier<T>> fields,
        Supplier<TwoPhaseObjectCopier<T>> sameFields, boolean shallow) {
        this.values = new ValuesCopier<>(model, shallow);
        this.fields = fields;
        this.sameFields = sameFields;
        this.model = model;
        this.shallow = shallow;
    }

    @HotPath
    @Override
    public ObjectCopier<T> choose(T original) {
        return shallow || HashKeys.knownAtOnce(model.read(original), model.isMap()) ? values : checkedFields;
    }

    @Override
    public boolean readsOriginal() {
        return true;
    }

    private void rebuildIfKeysNotFound(T clone, CopyContext context) throws Exception {
        Object[] elements = model.read(clone);
        int step = model.isMap() ? 2 : 1;
        for (int k = 0; k < elements.length; k += step) {
            boolean found = clone instanceof Map ? ((Map<?, ?>) clone).containsKey(elements[k])
                : ((Collection<?>) clone).contains(elements[k]);
            if (!found) {
                sameFields.get().deepCopy(model.create(elements), clone, context);
                return;
            }
        }
    }

}
