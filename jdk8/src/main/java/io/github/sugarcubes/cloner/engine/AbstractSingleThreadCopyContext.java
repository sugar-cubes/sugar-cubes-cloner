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

import java.util.Map;
import java.util.function.Predicate;

import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Context which is used by single thread.
 *
 * @author Maxim Butov
 */
public abstract class AbstractSingleThreadCopyContext extends AbstractCopyContext {

    /**
     * Slot whose second phase is running.
     */
    private CloneSlot owner;

    /**
     * The copiers and the registered constants of the types of the copied objects.
     */
    private final TypeTable types = new TypeTable();

    /**
     * Creates context with specified copier provider and predefined cloned objects.
     *
     * @param copierProvider copier provider
     * @param clones predefined cloned objects
     */
    public AbstractSingleThreadCopyContext(CopierProvider copierProvider, Map<Object, Object> clones) {
        super(copierProvider, new IdentitySlotMap(), clones);
    }

    @HotPath
    @Override
    CloneSlot newSlot(Object original) {
        return new SingleThreadCloneSlot(original);
    }

    @HotPath
    @Override
    @SuppressWarnings("unchecked")
    <T> ObjectCopier<T> copierOf(T original) {
        TypeTable.Entry entry = types.get(original.getClass());
        ObjectCopier<?> copier = entry.copier;
        if (copier == null) {
            if (entry.perObject) {
                return super.copierOf(original);
            }
            copier = typeCopier(entry.type);
            if (copier == null) {
                entry.perObject = true;
                return super.copierOf(original);
            }
            // the type is met for the first time in this context: its constants are registered once, here, and the
            // copying of every object needs no check
            if (copier != ObjectCopier.NOOP && copier != ObjectCopier.NULL && !entry.constantsRegistered) {
                registerConstantsOf(entry.type);
                entry.constantsRegistered = true;
            }
            entry.copier = copier;
        }
        // not ChoosingCopier.chooseFor(): the check is inline, a call would add a level of inlining for every object
        return copier instanceof ChoosingCopier ? ((ChoosingCopier<T>) copier).choose(original) : (ObjectCopier<T>) copier;
    }

    @HotPath
    @Override
    void registerConstants(Class<?> type) {
        TypeTable.Entry entry = types.get(type);
        if (!entry.constantsRegistered) {
            registerConstantsOf(type);
            entry.constantsRegistered = true;
        }
    }

    /**
     * Nobody else can complete a slot which is not ready: the current thread works on it up the stack or it waits
     * for such a slot, so it is a reference cycle.
     */
    @Override
    boolean await(CloneSlot slot, Object original, Predicate<CloneSlot> ready) {
        if (ready.test(slot)) {
            return true;
        }
        if (slot.isFailed()) {
            throw failed(original);
        }
        return slot.isClaimable();
    }

    /**
     * Depth of nested copy constructors.
     */
    private final int[] constructionDepth = new int[1];

    @HotPath
    @Override
    int[] constructionDepth() {
        return constructionDepth;
    }

    @HotPath
    @Override
    CloneSlot getOwner() {
        return owner;
    }

    @HotPath
    @Override
    void setOwner(CloneSlot owner) {
        this.owner = owner;
    }

}
