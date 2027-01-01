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
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import java.util.function.Consumer;
import java.util.function.Predicate;

import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Slot for the parallel context: the changes of the state are synchronized on the slot, waiting threads use
 * {@link Object#wait(long)}. Every change publishes the state in a volatile field, so the state is read without the
 * monitor: an object is looked up and checked more often than it changes.
 *
 * @author Maxim Butov
 */
@HotPath
final class ConcurrentCloneSlot extends CloneSlot {

    /**
     * Bit of {@link #published} after the flags of the state: the clone is set.
     */
    private static final int HAS_CLONE = POSTPONED << 1;

    private static final AtomicIntegerFieldUpdater<ConcurrentCloneSlot> PUBLISHED =
        AtomicIntegerFieldUpdater.newUpdater(ConcurrentCloneSlot.class, "published");

    /**
     * The flags of the state and {@link #HAS_CLONE}, written under the monitor after every change: a thread which reads
     * them sees also the clone, the copier and the busy thread written before.
     *
     * <p>Written by {@code lazySet()}, without the full barrier of a volatile write: a thread may read the state of
     * another slot before its own change is seen by the others. Only the search for a reference cycle depends on that
     * order, {@link ThreadWaits#start(CloneSlot)} restores it.</p>
     */
    private volatile int published;

    /**
     * Thread which creates or completes the clone, {@code null} if nobody does. Written under the monitor before
     * {@link #published}.
     */
    private Thread busyThread;

    /**
     * See {@link #isIdle()}.
     */
    private volatile boolean idle;

    /**
     * Number of threads waiting for a change: a change which nobody waits for notifies nobody.
     */
    private int waiters;

    /**
     * Creates a slot for an object which is not copied yet.
     *
     * @param original original object
     */
    ConcurrentCloneSlot(Object original) {
        super(original);
    }

    /**
     * Publishes the state after a change, under the monitor.
     */
    private void publish() {
        PUBLISHED.lazySet(this, state() | (super.getClone() != null ? HAS_CLONE : 0));
    }

    private boolean is(int flag) {
        return (published & flag) != 0;
    }

    @Override
    protected void signalChange() {
        // called under the monitor by the synchronized methods below
        if (waiters != 0) {
            notifyAll();
        }
    }

    @Override
    // the callers wait in a loop, checking the state and the time left
    @SuppressWarnings("WaitNotInLoop")
    synchronized void awaitChange(Predicate<CloneSlot> ready, long timeoutMillis) throws InterruptedException {
        if (mustWait(ready)) {
            waiters++;
            try {
                wait(timeoutMillis);
            }
            finally {
                waiters--;
            }
        }
    }

    @Override
    synchronized void wake() {
        signalChange();
    }

    @Override
    Object getClone() {
        return is(HAS_CLONE) ? super.getClone() : null;
    }

    @Override
    boolean isCompleted() {
        return is(COMPLETED);
    }

    @Override
    boolean isFailed() {
        return is(FAILED);
    }

    @Override
    boolean isDeeplyCompleted() {
        return is(DEEPLY_COMPLETED);
    }

    @Override
    synchronized void deeplyCompleted() {
        super.deeplyCompleted();
        publish();
    }

    @Override
    boolean isClaimable() {
        return is(CLAIMABLE);
    }

    @Override
    boolean isUnstarted() {
        return (published & ~(AWAITED_BY_POSTPONED | POSTPONED)) == 0;
    }

    @Override
    synchronized void postpone(CloneSlot blocker) {
        super.postpone(blocker);
        publish();
    }

    @Override
    synchronized boolean isPostponed() {
        return super.isPostponed();
    }

    @Override
    synchronized boolean awaitedBy(CloneSlot slot) {
        // it may have failed meanwhile in another thread, which then has taken those who wait
        boolean awaited = !super.isFailed() && super.awaitedBy(slot);
        publish();
        return awaited;
    }

    @Override
    synchronized List<CloneSlot> takePostponed() {
        List<CloneSlot> taken = super.takePostponed();
        publish();
        return taken;
    }

    @Override
    boolean isBusy() {
        return is(BUSY);
    }

    /**
     * {@inheritDoc}
     *
     * <p>Read without the monitor, as the other threads walk the slots looking for a reference cycle: a stale thread
     * is checked again by the walk.</p>
     */
    @Override
    Thread getBusyThread() {
        return is(BUSY) ? busyThread : null;
    }

    /**
     * {@inheritDoc}
     *
     * <p>Only the current thread makes itself busy and not busy, so it reads its own writes without the monitor.</p>
     */
    @Override
    boolean isBusyByCurrentThread() {
        return busyThread == Thread.currentThread();
    }

    @Override
    void setIdle(boolean idle) {
        this.idle = idle;
    }

    @Override
    boolean isIdle() {
        return idle;
    }

    @Override
    void setBusy(boolean busy) {
        // called under the monitor by the synchronized methods of the base class
        super.setBusy(busy);
        // the driver of the thread says so later; mostly it is false already, a volatile write costs a full barrier
        if (idle) {
            idle = false;
        }
        busyThread = busy ? Thread.currentThread() : null;
    }

    @Override
    synchronized CloneSlot[] getBlockers() {
        return super.getBlockers();
    }

    /**
     * {@inheritDoc}
     *
     * <p>The copier is set together with the clone, so it is read after the clone, without the monitor.</p>
     */
    @Override
    TwoPhaseObjectCopier<Object> getCopier() {
        return is(HAS_CLONE) ? super.getCopier() : null;
    }

    @Override
    synchronized boolean start() {
        boolean started = super.start();
        publish();
        return started;
    }

    @Override
    synchronized List<Subscription> register(Object clone) {
        List<Subscription> subscriptions = super.register(clone);
        publish();
        return subscriptions;
    }

    @Override
    synchronized List<Subscription> created(Object clone, TwoPhaseObjectCopier<Object> copier) {
        List<Subscription> subscriptions = super.created(clone, copier);
        publish();
        return subscriptions;
    }

    @Override
    synchronized Object subscribe(Subscription subscription) {
        return super.subscribe(subscription);
    }

    @Override
    synchronized boolean claimSecondPhase() {
        boolean claimed = super.claimSecondPhase();
        publish();
        return claimed;
    }

    @Override
    synchronized void completed() {
        super.completed();
        publish();
    }

    @Override
    synchronized void secondPhaseDone() {
        super.secondPhaseDone();
        publish();
    }

    @Override
    synchronized void addHole(CloneSlot blocker) {
        super.addHole(blocker);
    }

    @Override
    synchronized void holeFilled(CloneSlot blocker) {
        super.holeFilled(blocker);
        publish();
    }

    @Override
    synchronized void asked(Object original) {
        super.asked(original);
    }

    @Override
    void forEachAsked(Consumer<Object> action) {
        List<Object> asked = new ArrayList<>();
        synchronized (this) {
            super.forEachAsked(asked::add);
        }
        asked.forEach(action);
    }

    @Override
    synchronized void fail() {
        super.fail();
        publish();
    }

    /**
     * {@inheritDoc}
     *
     * <p>A slot which the current thread is not busy with is released without the monitor: mostly the thread has
     * already finished with it.</p>
     */
    @Override
    List<Subscription> release(boolean done) {
        if (!isBusyByCurrentThread()) {
            return Collections.emptyList();
        }
        synchronized (this) {
            List<Subscription> subscriptions = super.release(done);
            publish();
            return subscriptions;
        }
    }

}
