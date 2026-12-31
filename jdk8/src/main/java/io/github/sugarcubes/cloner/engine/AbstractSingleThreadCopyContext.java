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

import java.util.ArrayDeque;
import java.util.Deque;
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
     * The tables of types of the cloner, which lent {@link #types}.
     */
    private final TypeTables tables;

    /**
     * The copiers and the registered constants of the types of the copied objects.
     */
    private final TypeTable types;

    /**
     * Number of this copy in {@link #types}.
     */
    private final long copy;

    /**
     * Creates context with specified copier provider and predefined cloned objects.
     *
     * @param copierProvider copier provider
     * @param clones predefined cloned objects
     */
    public AbstractSingleThreadCopyContext(CopierProvider copierProvider, Map<Object, Object> clones) {
        this(copierProvider, clones, new TypeTables());
    }

    /**
     * Creates context with specified copier provider, predefined cloned objects and the tables of types of the cloner.
     *
     * @param copierProvider copier provider
     * @param clones predefined cloned objects
     * @param tables tables of types of the cloner, which lend one to this copy
     */
    AbstractSingleThreadCopyContext(CopierProvider copierProvider, Map<Object, Object> clones, TypeTables tables) {
        super(copierProvider, new IdentitySlotMap(), clones);
        this.tables = tables;
        this.types = tables.lend();
        this.copy = types.startCopy();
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
        if (entry.seenIn != copy) {
            firstInCopy(entry);
        }
        ObjectCopier<?> copier = entry.copier;
        if (copier == null) {
            // chosen per object
            return super.copierOf(original);
        }
        // the check is inline, a call would add a level of inlining for every object
        return copier instanceof ChoosingCopier ? choose(original, (ChoosingCopier<T>) copier) : (ObjectCopier<T>) copier;
    }

    /**
     * The type is met for the first time in this copy: its copier is chosen once, in the first copy which uses the
     * table; its constants are registered in every copy, here, so the copying of every object needs no check.
     */
    private void firstInCopy(TypeTable.Entry entry) {
        if (entry.copier == null && !entry.perObject) {
            ObjectCopier<?> copier = typeCopier(entry.type);
            if (copier != null) {
                entry.copier = copier;
            }
            else {
                entry.perObject = true;
            }
        }
        ObjectCopier<?> copier = entry.copier;
        if (copier != null && copier != ObjectCopier.NOOP && copier != ObjectCopier.NULL && entry.constantsIn != copy) {
            registerConstants(constantsOf(entry));
            entry.constantsIn = copy;
        }
        entry.seenIn = copy;
    }

    @HotPath
    @Override
    void registerConstants(Class<?> type) {
        TypeTable.Entry entry = types.get(type);
        if (entry.constantsIn != copy) {
            registerConstants(constantsOf(entry));
            entry.constantsIn = copy;
        }
    }

    /**
     * Returns the constants of the type of the entry, asks the provider in the first copy which needs them only,
     * unless the provider does not keep them either (they are read in a static initializer).
     */
    private Object[] constantsOf(TypeTable.Entry entry) {
        Object[] constants = entry.constants;
        if (constants == null) {
            constants = constantsOf(entry.type);
            if (keepsConstants(entry.type)) {
                entry.constants = constants;
            }
        }
        return constants;
    }

    @Override
    void release() {
        tables.giveBack(types);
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
     * Depth of the objects created whole nested in each other, see {@link #constructionDepth()}.
     */
    private final int[] constructionDepth = new int[1];

    /**
     * Driver of the objects created from values without recursion, see {@link #getDriver()}.
     */
    private ValuesDriver driver;

    /**
     * See {@link #getFailure()}.
     */
    private CopyFailure failure;

    /**
     * The search for what the values reference, see {@link #completeDeeply(CloneSlot)}, created by the first walk.
     */
    private Regions regions;

    /**
     * {@inheritDoc}
     *
     * <p>Every reference is followed once in a copy, see {@link Regions}.</p>
     */
    @Override
    void completeDeeply(CloneSlot start) throws Exception {
        if (regions == null) {
            References references = references();
            if (references == null) {
                return;
            }
            regions = new Regions(this, references);
        }
        regions.complete(start);
    }

    @Override
    void doneForWalk(CloneSlot slot) {
        regions.done(slot);
    }

    @Override
    void forgetWalks() {
        if (regions != null) {
            regions.forget();
        }
    }

    /**
     * Slots of the postponed objects which are created when nothing else is left to do, unless something needs them
     * before, {@code null} until the first one.
     */
    private Deque<CloneSlot> last;

    @Override
    void scheduleLast(CloneSlot slot) {
        if (last == null) {
            last = new ArrayDeque<>();
        }
        last.add(slot);
    }

    /**
     * Creates the next object of {@link #scheduleLast(CloneSlot)}.
     *
     * @return {@code false} if there is none
     * @throws Exception if copying fails
     */
    boolean createdLast() throws Exception {
        CloneSlot slot = last != null ? last.poll() : null;
        if (slot == null) {
            return false;
        }
        createPostponed(slot);
        return true;
    }

    @HotPath
    @Override
    int[] constructionDepth() {
        return constructionDepth;
    }

    @Override
    ValuesDriver getDriver() {
        return driver;
    }

    @Override
    void setDriver(ValuesDriver driver) {
        this.driver = driver;
    }

    @Override
    CopyFailure getFailure() {
        return failure;
    }

    @Override
    void setFailure(CopyFailure failure) {
        this.failure = failure;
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
