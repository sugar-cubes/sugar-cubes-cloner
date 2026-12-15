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
            if (slot.isCompleted() && !slot.isDeeplyCompleted()) {
                completeDeeply(slot);
            }
        }
        return clone;
    }

    @HotPath
    @Override
    public void thenInvoke(Callable<?> task) throws Exception {
        task.call();
    }

    @Override
    public void complete() throws Throwable {
    }

}
