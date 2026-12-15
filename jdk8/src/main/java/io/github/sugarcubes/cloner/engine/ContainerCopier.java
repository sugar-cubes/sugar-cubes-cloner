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

import java.util.concurrent.atomic.AtomicInteger;

import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;
import io.github.sugarcubes.cloner.spi.ContainerModel;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Copier of collections and maps which do not hash their keys. Gets from the low-level {@link ContainerModel} how to
 * create an empty container, to list and to put elements, and decides itself what to copy: rebuilds the container
 * from copied elements instead of copying its internal structure.
 *
 * <p>Elements being created right now (reference cycles) are put later; elements are put in order when all of them
 * are known.</p>
 *
 * @see HashContainerCopier
 *
 * @param <T> container type
 * @author Maxim Butov
 */
public class ContainerCopier<T> extends TwoPhaseObjectCopier<T> {

    private final ContainerModel<T> model;

    private final boolean shallow;

    private final ModCounts modCounts;

    /**
     * Copying of the counters of the class of the last copied container: the copier copies the containers of one
     * class, so it asks the cache of the counters once. Immutable, so it may be read without synchronization.
     */
    private ModCounts.Counters counters;

    /**
     * Creates the copier.
     *
     * @param model low-level model of the container
     * @param shallow shallow mode: elements are put as is
     */
    public ContainerCopier(ContainerModel<T> model, boolean shallow) {
        this(model, shallow, ModCounts.NONE);
    }

    /**
     * Creates the copier which also copies the counters of modifications of the original into the rebuilt clone.
     *
     * @param model model of the containers
     * @param shallow shallow mode, the clone gets the original elements
     * @param modCounts copier of the counters of modifications
     */
    ContainerCopier(ContainerModel<T> model, boolean shallow, ModCounts modCounts) {
        this.model = model;
        this.shallow = shallow;
        this.modCounts = modCounts;
    }

    @HotPath
    @Override
    public T allocate(T original) throws Exception {
        return model.create(original);
    }

    @HotPath
    @Override
    public void deepCopy(T original, T clone, CopyContext context) throws Exception {
        deepCopy(original, clone, context, model.elements(original));
    }

    /**
     * Lists the elements of the container which its clone is built of.
     *
     * @param original original container
     * @return elements, keys and values in turn for a map
     */
    Object[] elements(T original) {
        return model.elements(original);
    }

    /**
     * Copies the elements listed already into the clone.
     *
     * @param original original container
     * @param clone clone
     * @param context copy context
     * @param elements elements of the original, replaced by their copies
     * @throws Exception if an element cannot be copied
     */
    @HotPath
    void deepCopy(T original, T clone, CopyContext context, Object[] elements) throws Exception {
        if (shallow) {
            fill(original, clone, elements);
            return;
        }
        int[] pending = null;
        int pendingCount = 0;
        for (int k = 0, length = elements.length; k < length; k++) {
            Object copy = context.copyNow(elements[k]);
            if (copy != CopyContext.PENDING) {
                elements[k] = copy;
            }
            else {
                if (pending == null) {
                    pending = new int[length];
                }
                pending[pendingCount++] = k;
            }
        }
        if (pendingCount == 0) {
            fill(original, clone, elements);
            return;
        }
        AtomicInteger unknown = new AtomicInteger(pendingCount + 1);
        for (int k = 0; k < pendingCount; k++) {
            int index = pending[k];
            Object element = elements[index];
            elements[index] = null;
            context.subscribe(element, later -> {
                elements[index] = later;
                fillIfKnown(original, clone, elements, unknown);
            });
        }
        fillIfKnown(original, clone, elements, unknown);
    }

    @HotPath
    private void fillIfKnown(T original, T clone, Object[] elements, AtomicInteger unknown) throws Exception {
        if (unknown.decrementAndGet() == 0) {
            fill(original, clone, elements);
        }
    }

    /**
     * Fills the clone and gives it the counter of modifications of the original, which views and iterators copied
     * with the container check.
     *
     * @param original original container
     * @param clone clone
     * @param elements elements of the clone
     * @throws Exception if the counter cannot be copied
     */
    @HotPath
    void fill(T original, T clone, Object[] elements) throws Exception {
        model.fill(clone, elements);
        ModCounts.Counters counters = this.counters;
        if (counters == null || counters.type != original.getClass()) {
            counters = modCounts.of(original.getClass());
            this.counters = counters;
        }
        counters.copy(original, clone);
    }

}
