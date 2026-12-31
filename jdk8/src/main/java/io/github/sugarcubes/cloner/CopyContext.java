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
package io.github.sugarcubes.cloner;

import java.util.concurrent.Callable;

/**
 * Context of the single cloning process.
 *
 * <p>A copier may catch an exception of the context and go on only if the failure leaves no clone incomplete: the object
 * itself is refused (a thread, an open file), or its copier fails before it registers the clone. If the clone of the
 * object, or of one which it references, is registered already but not filled, other objects may reference it: then
 * {@code clone()} throws the failure at its end, though the copier has caught it. To go on without what cannot be
 * copied, set a {@link CopyAction} for it, or clone it by another {@link Cloner}, whose failure leaves nothing here.</p>
 *
 * @author Maxim Butov
 */
public interface CopyContext {

    /**
     * Receives a clone.
     *
     * @param <T> object type
     */
    @FunctionalInterface
    interface CloneSetter<T> {

        /**
         * Receives the clone, e.g. sets it into a field.
         *
         * @param clone clone
         * @throws Exception if something went wrong
         */
        void set(T clone) throws Exception;

    }

    /**
     * Registers clone in the context.
     *
     * @param <T> object type
     * @param clone clone
     * @return clone
     */
    <T> T register(T clone);

    /**
     * Returns the instant copy of the object. It can be a copy, saved previously into cache, or fresh copy. The copy may not be
     * the full copy of the original object, the inner state can be processed later.
     *
     * <p>The clone is needed at once: in a reference cycle with an object created from copied values (a record, an
     * immutable collection) it may not exist yet, and the copy fails. A {@link TwoPhaseObjectCopier} whose objects may be
     * in such a cycle gets the clone by {@link #copy(Object, CloneSetter)}.</p>
     *
     * @param <T> object type
     * @param original original
     * @return clone
     * @throws Exception if something went wrong
     */
    <T> T copy(T original) throws Exception;

    /**
     * Marker returned by {@link #copyNow(Object)} when the clone cannot be got now.
     */
    Object PENDING = new Object() {
        @Override
        public String toString() {
            return "PENDING";
        }
    };

    /**
     * Copies the object if its clone exists or can be created now. Returns {@link #PENDING} if the object is being
     * created right now (a reference cycle through a single-phase copier, or another thread); then the caller
     * {@link #subscribe(Object, CloneSetter) subscribes} to the clone. Outside a second phase of a two-phase copier
     * works as {@link #copy(Object)} and never returns {@link #PENDING}.
     *
     * @param original original
     * @return clone or {@link #PENDING}
     * @throws Exception if something went wrong
     */
    Object copyNow(Object original) throws Exception;

    /**
     * Passes the clone of the object to the setter when it is registered, see {@link #copyNow(Object)}. Until then the
     * object copied by the current second phase is not complete. If the clone is already available, the setter is
     * called at once.
     *
     * @param <T> object type
     * @param original original
     * @param setter receiver of the clone
     * @throws Exception if something went wrong
     */
    <T> void subscribe(T original, CloneSetter<? super T> setter) throws Exception;

    /**
     * Copies the object and passes the clone to the setter, now or later, see {@link #copyNow(Object)}. Convenient,
     * but allocates the setter for every call, copiers on hot paths should use {@link #copyNow(Object)}.
     *
     * @param <T> object type
     * @param original original
     * @param setter receiver of the clone
     * @throws Exception if something went wrong
     */
    @SuppressWarnings("unchecked")
    default <T> void copy(T original, CloneSetter<? super T> setter) throws Exception {
        Object clone = copyNow(original);
        if (clone != PENDING) {
            setter.set((T) clone);
        }
        else {
            subscribe(original, setter);
        }
    }

    /**
     * Returns the copy of the object with its own state already copied (for a two-phase copier the second phase is
     * done), and so the objects it references, also when the object was copied before and its own references still
     * waited to be copied. Needed by copiers which create the clone from copied values, e.g. canonical constructors of
     * records, which may read the values through. If the object is part of a reference cycle with an object being
     * created by the current thread, its clone cannot be completed before that object's clone exists: then the clone is
     * returned incomplete, see {@link #isComplete(Object)}. What a single-phase copier has left to
     * {@link #thenInvoke(Callable)} is not waited for either.
     *
     * @param <T> object type
     * @param original original
     * @return clone
     * @throws Exception if something went wrong
     */
    <T> T copyComplete(T original) throws Exception;

    /**
     * Tells whether the clone of the object has its own state copied. A copier which has got an incomplete clone from
     * {@link #copyComplete(Object)} must keep exactly this clone in its own clone: it will be completed after the
     * own clone is registered.
     *
     * @param original original
     * @return {@code true} if the clone is complete or the object needs no copying
     */
    boolean isComplete(Object original);

    /**
     * Invokes task. It can be invoked immediately or later depending on the context implementation.
     * The result of callable is ignored.
     *
     * <p>A single-phase copier has finished its clone when it returns: the object counts as complete then, also if a
     * task still has to fill it. A record or another object created from copied values may get such a clone before the
     * task is invoked and find it empty. A copier which fills the clone later extends {@link TwoPhaseObjectCopier}:
     * its clone counts as complete after {@link TwoPhaseObjectCopier#deepCopy}.</p>
     *
     * @param task task
     * @throws Exception if something went wrong
     */
    void thenInvoke(Callable<?> task) throws Exception;

    /**
     * Registers a task which is invoked when the whole object graph is copied, e.g. to rebuild a container whose
     * structure depends on hash codes of copied objects. Tasks are invoked in a single thread, in the order of their
     * registration. A task may copy objects and register other tasks: the copies are completed and the other tasks
     * are invoked before the cloning ends.
     *
     * @param task task
     */
    void afterCopy(Callable<?> task);

}
