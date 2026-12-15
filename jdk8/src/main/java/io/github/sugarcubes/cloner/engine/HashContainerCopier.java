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


import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;
import io.github.sugarcubes.cloner.spi.ContainerModel;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Copier of collections and maps which hash their keys. A hash code of a copied key may be final only when the whole
 * object graph is copied, so the copier chooses for every container:
 * <ul>
 *     <li>if the hash codes of all keys are known at once (keys which are not copied, e.g. strings and enums, or keys
 *     hashed by identity), the container is rebuilt from copied elements by {@link ContainerCopier} and is complete
 *     after its second phase;</li>
 *     <li>otherwise it is copied by fields, keeping the hash codes of the original keys, which are right for keys
 *     hashed by their state. After the whole graph is copied, the container is checked and rebuilt from its own
 *     elements if some key is not found. Until then its content may be incomplete for the copiers which need it
 *     complete, e.g. a record constructor making a defensive copy.</li>
 * </ul>
 *
 * @param <T> container type
 * @author Maxim Butov
 */
public class HashContainerCopier<T> extends TwoPhaseObjectCopier<T> {

    private static final Object[] NO_ELEMENTS = new Object[0];

    private final ContainerCopier<T> rebuilding;

    private final Supplier<TwoPhaseObjectCopier<T>> fields;

    private final ContainerModel<T> model;

    private final boolean shallow;

    /**
     * Whether the container may be created by the model: not for a subclass, copied by its fields always.
     */
    private final boolean rebuildable;

    /**
     * Creates the copier.
     *
     * @param fields copier of the container fields, needed only for keys hashed by their state
     * @param model low-level model of the container
     * @param shallow shallow mode: keys are the original ones
     */
    public HashContainerCopier(Supplier<TwoPhaseObjectCopier<T>> fields, ContainerModel<T> model, boolean shallow) {
        this(fields, model, shallow, ModCounts.NONE);
    }

    /**
     * Creates the copier which also copies the counters of modifications of the original into the rebuilt clone.
     *
     * @param fields copier by fields
     * @param model model of the containers
     * @param shallow shallow mode
     * @param modCounts copier of the counters of modifications
     */
    HashContainerCopier(Supplier<TwoPhaseObjectCopier<T>> fields, ContainerModel<T> model, boolean shallow,
        ModCounts modCounts) {
        this(fields, model, shallow, modCounts, true);
    }

    private HashContainerCopier(Supplier<TwoPhaseObjectCopier<T>> fields, ContainerModel<T> model, boolean shallow,
        ModCounts modCounts, boolean rebuildable) {
        this.rebuilding = new ContainerCopier<>(model, shallow, modCounts);
        this.fields = fields;
        this.model = model;
        this.shallow = shallow;
        this.rebuildable = rebuildable;
    }

    /**
     * Creates the copier of a subclass of a container of the JDK by the model of the container: the subclass is copied
     * by its fields, keeping its own state, and after the whole graph is copied it is rebuilt by its API if some key
     * is not found.
     *
     * @param <T> type of the subclass
     * @param fields copier of the subclass by its fields
     * @param model model of the container of the JDK
     * @return copier
     */
    @SuppressWarnings("unchecked")
    static <T> HashContainerCopier<T> ofSubclass(Supplier<TwoPhaseObjectCopier<T>> fields, ContainerModel<?> model) {
        return new HashContainerCopier<>(fields, (ContainerModel<T>) model, false, ModCounts.NONE, false);
    }

    @HotPath
    @Override
    public T allocate(T original) throws Exception {
        return rebuildable && hashCodesKnownAtOnce(original) ? rebuilding.allocate(original)
            : fields.get().allocate(original);
    }

    @HotPath
    @Override
    public void deepCopy(T original, T clone, CopyContext context) throws Exception {
        if (rebuildable) {
            // the elements are listed once, for the check and for the copy
            Object[] elements = model.elements(original);
            if (shallow || HashKeys.knownAtOnce(elements, model.isMap())) {
                rebuilding.deepCopy(original, clone, context, elements);
                return;
            }
        }
        fields.get().deepCopy(original, clone, context);
        context.afterCopy(() -> {
            rebuildIfKeysNotFound(original, clone);
            return null;
        });
    }

    /**
     * Lists the elements of the container if it may be built again from them; a subclass is copied by its fields
     * only, and its elements are not listed, which might run its own code.
     *
     * @param original original container
     * @return elements, keys and values in turn for a map, none for a subclass
     */
    Object[] elementsIfRebuildable(T original) {
        return rebuildable ? model.elements(original) : NO_ELEMENTS;
    }

    /**
     * Tells whether the hash codes of the keys of the container are known at once. The keys of the JDK containers are
     * iterated as they are, without listing the elements.
     */
    @HotPath
    private boolean hashCodesKnownAtOnce(T original) {
        if (shallow) {
            return true;
        }
        if (model.isMap() && original instanceof Map) {
            return HashKeys.knownAtOnce(((Map<?, ?>) original).keySet());
        }
        if (!model.isMap() && original instanceof Collection) {
            return HashKeys.knownAtOnce((Collection<?>) original);
        }
        return HashKeys.knownAtOnce(model.elements(original), model.isMap());
    }

    /**
     * Clears the clone and fills it again by the methods of its class, which may refuse.
     */
    private void rebuild(T original, T clone, Object[] elements) throws Exception {
        try {
            model.clear(clone);
            rebuilding.fill(original, clone, elements);
        }
        catch (ClonerException e) {
            throw e;
        }
        catch (RuntimeException e) {
            throw new ClonerException(String.format("Cannot copy %s: the hash codes of its keys are other in the "
                + "clone, so the clone is cleared and filled again by the methods of the class, which failed. Set a "
                + "copier for the class.", clone.getClass().getName()), e);
        }
    }

    @HotPath
    private void rebuildIfKeysNotFound(T original, T clone) throws Exception {
        Object[] elements = model.elements(clone);
        int step = model.isMap() ? 2 : 1;
        for (int k = 0; k < elements.length; k += step) {
            if (!model.containsKey(clone, elements[k])) {
                rebuild(original, clone, elements);
                return;
            }
        }
    }

}
