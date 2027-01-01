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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * State of copying of one original object.
 *
 * <p>A slot goes through the states: new, creating (a thread copies the object), created (the clone exists, for a
 * two-phase copier the second phase is waiting to be claimed), completing (a thread runs the second phase) and
 * completed (the own state of the clone is copied). A copier which throws leaves the slot failed.</p>
 *
 * <p>The second phase may meet an object whose clone is being created right now (a reference cycle through a
 * single-phase copier, or another thread). Then it subscribes to that object's slot instead of waiting, and the
 * slot stays not completed until all such holes are filled.</p>
 *
 * <p>The state machine is not synchronized; {@link SingleThreadCloneSlot} is used by single-thread contexts and for
 * predefined clones, {@link ConcurrentCloneSlot} synchronizes it for the parallel context.</p>
 *
 * @author Maxim Butov
 */
@HotPath("a slot keeps the state of every copied object")
abstract class CloneSlot {

    private static final CloneSlot[] NO_SLOTS = {};

    static final int COMPLETED = 1;

    static final int FAILED = 2;

    /**
     * The second phase is waiting to be claimed.
     */
    static final int CLAIMABLE = 4;

    static final int SECOND_PHASE_DONE = 8;

    /**
     * A thread creates or completes the clone.
     */
    static final int BUSY = 16;

    /**
     * The clone is complete together with everything it references, see
     * {@link AbstractCopyContext#completeDeeply(CloneSlot)}.
     */
    static final int DEEPLY_COMPLETED = 32;

    /**
     * See {@link #waitedByWalk()}.
     */
    static final int WAITED_BY_WALK = 64;

    /**
     * Objects wait for this one to be created again, see {@link #postpone(CloneSlot)}.
     */
    static final int AWAITED_BY_POSTPONED = 128;

    /**
     * The object has been postponed at least once, see {@link #postpone(CloneSlot)}. Stays set: it only tells to ask
     * {@link #isPostponed()}, so the other objects, almost all, are started by one test of the state.
     */
    static final int POSTPONED = 256;

    /**
     * The original object, the key of the slot in a {@link SlotMap}; final, so a slot published by a race is seen
     * with its original.
     */
    final Object original;

    private Object clone;

    private int state;

    /**
     * Copier of the second phase, set when the first phase is done.
     */
    private TwoPhaseObjectCopier<Object> copier;

    /**
     * Data needed only for reference cycles and waiting, created on demand to keep slots small.
     */
    private Rare rare;

    /**
     * Rarely needed data of a slot.
     */
    private static final class Rare {

        /**
         * Subscriptions of other slots waiting for the clone of this slot.
         */
        private List<Subscription> subscriptions;

        /**
         * Slots whose clones this slot waits for.
         */
        private final Holes holes = new Holes();

        /**
         * Slots of the objects which are created again after this one, {@code null} if none.
         */
        private List<CloneSlot> postponed;

        /**
         * Originals which the copier of the user has asked the context for, {@code null} if none.
         */
        private List<Object> asked;

    }

    /**
     * Subscription of a slot to the clone of another slot.
     */
    static final class Subscription {

        final CloneSlot owner;

        final CopyContext.CloneSetter<Object> setter;

        Subscription(CloneSlot owner, CopyContext.CloneSetter<Object> setter) {
            this.owner = owner;
            this.setter = setter;
        }

    }

    /**
     * Creates a slot for an object which is not copied yet.
     *
     * @param original original object
     */
    CloneSlot(Object original) {
        this.original = original;
    }

    /**
     * Creates a completed slot for a predefined clone.
     *
     * @param original original object
     * @param clone clone
     */
    CloneSlot(Object original, Object clone) {
        this.original = original;
        this.clone = clone;
        // the context completes nothing which it references
        this.state = COMPLETED | DEEPLY_COMPLETED;
    }

    /**
     * Notifies waiting threads about a change of the state.
     */
    protected abstract void signalChange();

    /**
     * Wakes the threads which wait for a change: what the object depends on has changed.
     */
    void wake() {
        signalChange();
    }

    /**
     * Waits for a change of the state unless the slot is already ready, failed or claimable. The wait is limited,
     * so the caller can check for a reference cycle again.
     *
     * @param ready readiness condition
     * @param timeoutMillis maximal waiting time
     * @throws InterruptedException if the current thread is interrupted
     */
    abstract void awaitChange(Predicate<CloneSlot> ready, long timeoutMillis) throws InterruptedException;

    /**
     * Tells whether waiting is needed. Must be called by {@link #awaitChange(Predicate, long)} implementations.
     *
     * @param ready readiness condition
     * @return {@code true} if the slot is neither ready, nor failed, nor claimable
     */
    final boolean mustWait(Predicate<CloneSlot> ready) {
        return !ready.test(this) && !is(FAILED) && !is(CLAIMABLE);
    }

    private boolean is(int flag) {
        return (state & flag) != 0;
    }

    /**
     * Returns the flags of the state, for a subclass which publishes them.
     *
     * @return flags
     */
    final int state() {
        return state;
    }

    private Rare rare() {
        if (rare == null) {
            rare = new Rare();
        }
        return rare;
    }

    Object getClone() {
        return clone;
    }

    boolean isCreated() {
        return getClone() != null;
    }

    boolean isCompleted() {
        return is(COMPLETED);
    }

    boolean isFailed() {
        return is(FAILED);
    }

    /**
     * Tells whether the clone is complete together with everything it references.
     *
     * @return {@code true} if known so
     */
    boolean isDeeplyCompleted() {
        return is(DEEPLY_COMPLETED);
    }

    /**
     * The clone is complete together with everything it references.
     */
    void deeplyCompleted() {
        state |= DEEPLY_COMPLETED;
    }

    /**
     * A walk which completes what a value references waits for this object, being created or completed, see
     * {@link Regions}: the context tells the walk when it is done.
     */
    void waitedByWalk() {
        state |= WAITED_BY_WALK;
    }

    /**
     * Tells whether a walk waits for this object.
     *
     * @return {@code true} if a walk waits
     */
    boolean isWaitedByWalk() {
        return is(WAITED_BY_WALK);
    }

    /**
     * The walk does not wait for this object any more.
     */
    void notWaitedByWalk() {
        state &= ~WAITED_BY_WALK;
    }

    /**
     * Tells whether a walk or postponed objects wait for this object.
     *
     * @return {@code true} if something is to be done when the object is created
     */
    boolean isAwaited() {
        return is(WAITED_BY_WALK | AWAITED_BY_POSTPONED);
    }

    boolean isClaimable() {
        return is(CLAIMABLE);
    }

    /**
     * Tells whether nobody has started to copy the object: its creation may be a task which has not run yet.
     *
     * @return {@code true} if the slot is new
     */
    boolean isUnstarted() {
        return clone == null && (state & ~(WAITED_BY_WALK | AWAITED_BY_POSTPONED | POSTPONED)) == 0;
    }

    /**
     * The current thread gives the creation of the object up: it needs the clone of another object, which exists
     * later, see {@link AbstractCopyContext#postpone(CloneSlot, CloneSlot)}. The slot waits for that object by a hole and
     * nobody starts it until the hole is filled; those who have subscribed to the clone get it then.
     *
     * @param blocker slot of the object which is needed, {@code null} if the object may be created at any time
     */
    void postpone(CloneSlot blocker) {
        if (blocker != null) {
            addHole(blocker);
        }
        if (rare != null) {
            rare.asked = null;
        }
        state |= POSTPONED;
        setBusy(false);
        signalChange();
    }

    /**
     * Tells whether the object is not created because it waits for another one, see {@link #postpone(CloneSlot)}.
     *
     * @return {@code true} if it waits
     */
    boolean isPostponed() {
        return clone == null && rare != null && !rare.holes.isEmpty();
    }

    /**
     * Remembers a postponed object which needs this one.
     *
     * @param slot slot of the postponed object
     * @return {@code false} if the clone of this object exists already, or never will
     */
    boolean awaitedBy(CloneSlot slot) {
        if (clone != null) {
            return false;
        }
        Rare rare = rare();
        if (rare.postponed == null) {
            rare.postponed = new ArrayList<>(1);
        }
        rare.postponed.add(slot);
        state |= AWAITED_BY_POSTPONED;
        return true;
    }

    /**
     * Returns the postponed objects which need this one, once.
     *
     * @return slots
     */
    List<CloneSlot> takePostponed() {
        if (rare == null || rare.postponed == null) {
            return Collections.emptyList();
        }
        List<CloneSlot> taken = rare.postponed;
        rare.postponed = null;
        state &= ~AWAITED_BY_POSTPONED;
        return taken;
    }

    boolean isBusy() {
        return is(BUSY);
    }

    /**
     * Returns the thread which creates or completes the clone.
     *
     * @return busy thread or {@code null} if nobody is busy with the slot
     */
    abstract Thread getBusyThread();

    /**
     * Tells whether the current thread creates or completes the clone.
     *
     * @return {@code true} if the current thread is busy with the slot
     */
    abstract boolean isBusyByCurrentThread();

    /**
     * Marks the current thread busy with the slot or not; a slot used by several threads remembers the thread.
     *
     * @param busy whether the current thread is busy with the slot
     */
    void setBusy(boolean busy) {
        state = busy ? state | BUSY : state & ~BUSY;
    }

    /**
     * The thread busy with the slot has put the creation of the object off or starts it: an object of the
     * {@link ValuesDriver}.
     *
     * @param idle whether the thread does something else before it starts the object
     */
    void setIdle(boolean idle) {
    }

    /**
     * Tells whether the thread busy with the slot is doing something else and may start the object at any time. If it
     * has started the object, what the thread does is needed by the object: if that waits for the object in turn, it is
     * a reference cycle. Known in the parallel mode, where the other threads ask.
     *
     * @return {@code true} if the thread has not started the object
     */
    boolean isIdle() {
        return false;
    }

    CloneSlot[] getBlockers() {
        return rare != null && !rare.holes.isEmpty() ? rare.holes.toArray() : NO_SLOTS;
    }

    TwoPhaseObjectCopier<Object> getCopier() {
        return copier;
    }

    /**
     * Makes the current thread the copier of the object if nobody has started copying it and it is not postponed.
     *
     * @return {@code true} if the current thread must copy the object
     */
    boolean start() {
        if (clone != null || (is(FAILED | BUSY | POSTPONED) && (is(FAILED | BUSY) || isPostponed()))) {
            return false;
        }
        setBusy(true);
        return true;
    }

    /**
     * Registers the clone. A single-phase copier may register it before it returns.
     *
     * @param clone clone
     * @return subscriptions to notify, or {@code null} if the clone is already registered
     */
    @SuppressWarnings("PMD.ReturnEmptyCollectionRatherThanNull")
    List<Subscription> register(Object clone) {
        if (this.clone != null) {
            return null;
        }
        this.clone = clone;
        signalChange();
        return takeSubscriptions();
    }

    /**
     * Registers the clone created by the first phase and the copier of the second phase which completes it.
     *
     * @param clone clone
     * @param copier copier which runs the second phase
     * @return subscriptions to notify
     */
    List<Subscription> created(Object clone, TwoPhaseObjectCopier<Object> copier) {
        this.clone = clone;
        this.copier = copier;
        this.state |= CLAIMABLE;
        setBusy(false);
        signalChange();
        return takeSubscriptions();
    }

    private List<Subscription> takeSubscriptions() {
        if (rare == null || rare.subscriptions == null) {
            return Collections.emptyList();
        }
        List<Subscription> taken = rare.subscriptions;
        rare.subscriptions = null;
        return taken;
    }

    /**
     * Subscribes the owner slot to the clone of this slot.
     *
     * @param subscription subscription
     * @return the clone if it already exists (the subscription is not stored then), otherwise {@code null}
     * @throws ClonerException if copying of the object has failed
     */
    Object subscribe(Subscription subscription) {
        if (clone != null) {
            return clone;
        }
        if (is(FAILED)) {
            throw AbstractCopyContext.failed(original);
        }
        Rare rare = rare();
        if (rare.subscriptions == null) {
            rare.subscriptions = new ArrayList<>(1);
        }
        rare.subscriptions.add(subscription);
        return null;
    }

    /**
     * Takes the second phase to run it in the current thread.
     *
     * @return {@code true} if the second phase is taken by the current thread
     */
    boolean claimSecondPhase() {
        if (!is(CLAIMABLE)) {
            return false;
        }
        state &= ~CLAIMABLE;
        setBusy(true);
        return true;
    }

    /**
     * Marks the clone of a single-phase copier completed.
     */
    void completed() {
        state |= COMPLETED;
        setBusy(false);
        signalChange();
    }

    /**
     * Marks the second phase done; the clone is completed when all holes are filled.
     */
    void secondPhaseDone() {
        state |= SECOND_PHASE_DONE;
        setBusy(false);
        completeIfNoHoles();
    }

    /**
     * Registers a hole: this slot waits for the clone of the blocker.
     *
     * @param blocker slot whose clone is waited for
     */
    void addHole(CloneSlot blocker) {
        rare().holes.add(blocker);
    }

    /**
     * Removes a hole after the clone of the blocker is set.
     *
     * @param blocker slot whose clone has been set
     */
    void holeFilled(CloneSlot blocker) {
        rare.holes.remove(blocker);
        completeIfNoHoles();
    }

    private void completeIfNoHoles() {
        if (is(SECOND_PHASE_DONE) && (rare == null || rare.holes.isEmpty())) {
            state |= COMPLETED;
        }
        signalChange();
    }

    /**
     * Remembers an original which the copier of the user, copying the object of this slot, has asked the context for.
     *
     * @param original original object
     */
    void asked(Object original) {
        Rare rare = rare();
        if (rare.asked == null) {
            rare.asked = new ArrayList<>();
        }
        rare.asked.add(original);
    }

    /**
     * Passes the originals remembered by {@link #asked(Object)} to the action.
     *
     * @param action action
     */
    void forEachAsked(Consumer<Object> action) {
        if (rare != null && rare.asked != null) {
            rare.asked.forEach(action);
        }
    }

    /**
     * Marks the slot failed, e.g. because an object it waits for has failed.
     */
    void fail() {
        state |= FAILED;
        signalChange();
    }

    /**
     * Releases the slot after the current thread has finished its work, marks it failed if the work is not done.
     *
     * @param done whether the work is done
     * @return subscriptions which will never get the clone, if the slot has failed
     */
    List<Subscription> release(boolean done) {
        if (!isBusyByCurrentThread()) {
            return Collections.emptyList();
        }
        setBusy(false);
        if (!done) {
            state |= FAILED;
        }
        signalChange();
        return done ? Collections.emptyList() : takeSubscriptions();
    }

}
