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
import java.util.concurrent.Callable;

import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Copy context with recursive invocations.
 *
 * @author Maxim Butov
 */
public class RecursiveCopyContext extends AbstractSingleThreadCopyContext {

    /**
     * See {@link #notDeepCount()}.
     */
    private int notDeep;

    /**
     * Creates an instance.
     *
     * @param copierProvider copier provider
     * @param clones predefined cloned objects
     */
    public RecursiveCopyContext(CopierProvider copierProvider, Map<Object, Object> clones) {
        this(copierProvider, clones, new TypeTables());
    }

    /**
     * Creates the context of a copy of a cloner.
     *
     * @param copierProvider copier provider
     * @param clones predefined clones
     * @param tables tables of types of the cloner
     */
    RecursiveCopyContext(CopierProvider copierProvider, Map<Object, Object> clones, TypeTables tables) {
        super(copierProvider, clones, tables);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Beyond {@link #MAX_CREATION_DEPTH} the objects created from values are created by the driver of the thread,
     * see {@link ValuesDriver}, not nested: an object met through the value may wait for one of them, so the value is
     * walked as in the other modes.</p>
     */
    @HotPath
    @Override
    public <T> T copyComplete(T original) throws Exception {
        T clone = super.copyComplete(original);
        if (getDriver() != null && clone != null && clone != original) {
            CloneSlot slot = slotOf(original);
            if (!slot.isDeeplyCompleted() && !slot.isBusyByCurrentThread()) {
                completeDeeply(slot);
            }
            if (!slot.isDeeplyCompleted()) {
                notDeep++;
            }
        }
        return clone;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Counted while the driver of the thread runs: until then an object is incomplete only if it waits for one being
     * created up the stack.</p>
     */
    @HotPath
    @Override
    int notDeepCount() {
        return notDeep;
    }

    @HotPath
    @Override
    public void thenInvoke(Callable<?> task) throws Exception {
        task.call();
    }

    /**
     * {@inheritDoc}
     *
     * <p>Created at once: an object is postponed only until an object up the stack is created, which has met it. If the
     * driver of the thread runs, after it.</p>
     */
    @Override
    void scheduleCreation(CloneSlot slot) throws Exception {
        ValuesDriver driver = getDriver();
        if (driver != null) {
            driver.rest.add(slot);
        }
        else {
            createPostponed(slot);
        }
    }

    @Override
    public void complete() throws Throwable {
        while (createdLast()) {
            // the next one
        }
    }

}
