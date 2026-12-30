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

import java.util.function.Supplier;

import io.github.sugarcubes.cloner.Cloner;
import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.platform.JdkPlatform;
import io.github.sugarcubes.cloner.platform.StoreFence;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Implementation of {@link Cloner}.
 *
 * @author Maxim Butov
 */
public class ClonerImpl implements Cloner {

    private static final StoreFence STORE_FENCE = JdkPlatform.current().storeFence();

    /**
     * Copier provider of the contexts, recognizes trivial originals.
     */
    private final CopierProvider copierProvider;

    /**
     * Creates context for the single copy process.
     */
    private final Supplier<? extends AbstractCopyContext> contextSupplier;

    /**
     * Number of objects of the last clone: the next context prepares for as many, a cloner usually clones similar
     * graphs. Read and written without synchronization, a hint.
     */
    private int lastSize;

    /**
     * Creates cloner with custom context supplier.
     *
     * @param copierProvider copier provider of the contexts
     * @param contextSupplier context supplier
     */
    public ClonerImpl(CopierProvider copierProvider, Supplier<? extends AbstractCopyContext> contextSupplier) {
        this.copierProvider = copierProvider;
        this.contextSupplier = contextSupplier;
    }

    /**
     * Returns the copier provider.
     *
     * @return copier provider
     */
    CopierProvider copierProvider() {
        return copierProvider;
    }

    @HotPath("every call of the cloner, hot for small graphs")
    @Override
    public <T> T clone(T object) {
        // trivial cases need no context
        if (object == null) {
            return null;
        }
        ObjectCopier<T> copier = copierOf(object);
        if (copier == ObjectCopier.NOOP) {
            return object;
        }
        if (copier == ObjectCopier.NULL) {
            return null;
        }
        return ClonerExceptionUtils.replaceException(() -> {
                AbstractCopyContext context = contextSupplier.get();
                try {
                    context.expect(lastSize);
                    T clone = context.copyGraph(object);
                    lastSize = context.size();
                    // the final fields are written after the allocation, not by a constructor
                    STORE_FENCE.fence();
                    return clone;
                }
                catch (StackOverflowError e) {
                    throw tooDeep(e);
                }
                catch (Exception e) {
                    throw context.toClonerException(e);
                }
                finally {
                    context.release();
                }
            }
        );
    }

    @HotPath
    private <T> ObjectCopier<T> copierOf(T object) {
        try {
            return copierProvider.getCopier(object);
        }
        catch (ClonerException e) {
            throw e;
        }
        catch (RuntimeException e) {
            // a policy or a predicate of the application
            throw new ClonerException(e);
        }
    }

    /**
     * The graph is nested deeper than the stack of the thread, of the caller or of an executor.
     */
    private static ClonerException tooDeep(StackOverflowError e) {
        return new ClonerException("The graph is too deep for the stack of the thread. In the recursive mode every "
            + "level of the graph is a level of the stack; in the other modes every level of Copyable objects and of "
            + "objects of single-phase custom copiers nested in each other. Clone in a thread with a larger stack "
            + "(the stackSize of the Thread constructor or -Xss), or give such a type a TwoPhaseObjectCopier.", e);
    }

}
