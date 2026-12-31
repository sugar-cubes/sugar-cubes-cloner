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

import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.UncopyableObjectException;

/**
 * Creates objects created from values (records, immutable collections, capturing lambdas) nested in each other
 * without recursion, for {@link ValuesCopier} beyond {@link AbstractCopyContext#MAX_CREATION_DEPTH}: a frame in the
 * heap for every object whose components are being copied.
 *
 * <ul>
 *     <li>A component which is an object created from values not started yet gets a frame of its own, its slot
 *     started by the current thread. The other components are copied by {@link CopyContext#copyComplete(Object)},
 *     as by the recursion.</li>
 *     <li>While the driver runs, a second phase which meets an object created from values not created yet, e.g. an
 *     element of a list which is a component, does not create it nested: {@link CopyContext#copyNow(Object)} gives
 *     it to the driver, see {@link #defer}, and leaves a hole. The driver creates it by a frame before the object which
 *     waits for the list, and the registration fills the hole. So a chain which alternates records and lists or
 *     objects copied by their fields does not nest either.</li>
 * </ul>
 *
 * @author Maxim Butov
 */
final class ValuesDriver {

    /**
     * Number of the runs of the driver nested in each other, see {@link #createIdle(CloneSlot)}, from which on an object
     * which is waited for is not created nested if it can be created after the component being copied, see
     * {@link #raiseIdle(CloneSlot)}: every nested run takes the stack of the thread.
     */
    private static final int MAX_NESTED_RUNS = 16;

    private final AbstractCopyContext context;

    /**
     * Frames of the objects whose components are being copied, the innermost first. A frame moved to the top is pushed
     * again: its occurrence under the top is skipped when it comes up, the object is created by then, see
     * {@link Frame#done}.
     */
    private final ArrayDeque<Frame> frames = new ArrayDeque<>();

    private final GivenFrames given = new GivenFrames();

    /**
     * What is created after the frames.
     */
    final DriverRest rest;

    /**
     * Number of the copiers which do not create their objects from values, of the second phases and the tasks of the
     * copiers of the user, running nested in the current thread while the driver runs, see
     * {@link #createWaited(CloneSlot)}.
     */
    int nestedCopiers;

    /**
     * Number of the runs nested in each other.
     */
    private int nestedRuns;

    /**
     * The component being copied by the innermost active frame, {@code null} if there is none.
     */
    private Object copied;

    /**
     * Owner of the context when the frame started to copy the component: another one is an object whose second
     * phase is running on the way, which needs its values at once, e.g. the keys of a hash table.
     */
    private CloneSlot copiedOwner;

    /**
     * Number of the frames moved to the top, see {@link #createFirst(CloneSlot)}.
     */
    private int raises;

    private ValuesDriver(AbstractCopyContext context) {
        this.context = context;
        this.rest = new DriverRest(context, given);
    }

    /**
     * An object whose components are being copied.
     */
    static final class Frame {

        final ValuesCopier<Object> copier;

        final Object original;

        /**
         * Slot of the object, {@code null} for the object the driver was started for: its creation is registered by
         * the context which called the copier.
         */
        final CloneSlot slot;

        final Object[] originals;

        final ValuesCopier.Rule[] rules;

        final Object[] copies;

        int index;

        /**
         * The frame which gets the clone as its next component, if it is still below; an object given by a second
         * phase gets it by the hole.
         */
        Frame outer;

        /**
         * {@link GivenFrames#count()} when the frame was started: those after them came
         * while its components were being copied.
         */
        int given;

        /**
         * The next component has been copied, but waits for frames moved to the top: it is copied again after them.
         */
        boolean copyAgain;

        /**
         * {@link AbstractCopyContext#notDeepCount()} when the frame was started: the object is deeply complete if its
         * components do not change it.
         */
        int notDeep = -1;

        /**
         * The frame has been on top of the stack: it copies its components.
         */
        boolean started;

        /**
         * The object is created, or its creation has failed or is postponed.
         */
        boolean done;

        Object clone;

        /**
         * The object is postponed: slot of the object which it needs.
         */
        CloneSlot blocker;

        /**
         * A component is being copied: the frame is up the stack of the thread.
         */
        boolean active;

        /**
         * Copies the component as the copier does, see {@link ValuesCopier#copyOf}.
         */
        void copy(int k, CopyContext context) throws Exception {
            setActive(true);
            try {
                copies[k] = ValuesCopier.copyOf(rules[k], originals[k], context);
            }
            finally {
                setActive(false);
            }
        }

        private void setActive(boolean active) {
            this.active = active;
            if (slot != null) {
                slot.setIdle(!active && !started);
            }
        }

        private void start() {
            started = true;
            setActive(false);
        }

        /**
         * Tells whether the object of the other frame is the next component, not copied yet: it could be created by a
         * nested run while this frame goes on.
         */
        boolean waitsFor(Frame component) {
            return !active && index < originals.length && originals[index] == component.original;
        }

        /**
         * Tells whether the thread is not copying a component of the frame up its stack, and the object is not created.
         */
        boolean isIdle() {
            return slot != null && !active && !done;
        }

        /**
         * Returns the slot which those who need the postponed object wait for.
         */
        CloneSlot postponedSlot() {
            return slot != null ? slot : blocker;
        }

        Frame(ValuesCopier<Object> copier, Object original, CloneSlot slot) {
            this.copier = copier;
            this.original = original;
            this.slot = slot;
            this.originals = copier.model.read(original);
            this.rules = copier.rules(originals.length);
            this.copies = new Object[originals.length];
            setActive(false);
        }

    }

    /**
     * Creates the clone of the object and of the objects created from values nested in it. If the thread runs a
     * driver already, e.g. a component of one of its frames is created on the way, the object gets a frame on top of
     * its stack: the objects given to the driver by second phases before are created first if the object needs them.
     *
     * @param <T> type
     * @param context context of the copy
     * @param copier copier of the object
     * @param original object
     * @return clone, not registered
     * @throws Exception if copying fails
     */
    @SuppressWarnings("unchecked")
    static <T> T create(AbstractCopyContext context, ValuesCopier<T> copier, T original) throws Exception {
        Frame root = new Frame((ValuesCopier<Object>) copier, original, null);
        ValuesDriver running = context.getDriver();
        if (running != null) {
            return (T) running.run(root);
        }
        ValuesDriver driver = new ValuesDriver(context);
        context.setDriver(driver);
        try {
            return (T) driver.runAll(root);
        }
        finally {
            context.setDriver(null);
            driver.rest.leave();
        }
    }

    /**
     * Creates the object for which the driver was started, then the rest, also if the object is postponed.
     */
    private Object runAll(Frame root) throws Exception {
        Object clone;
        try {
            clone = run(root);
        }
        catch (AbstractCopyContext.PostponedException e) {
            rest.create();
            throw e;
        }
        rest.create();
        return clone;
    }

    /**
     * Takes an object created from values which a second phase has met: its slot is started by the current thread,
     * the second phase leaves a hole for it.
     *
     * @param original object
     * @param copier copier of the object
     * @param slot slot of the object
     */
    @SuppressWarnings("unchecked")
    void defer(Object original, ValuesCopier<?> copier, CloneSlot slot) {
        given.add(new Frame((ValuesCopier<Object>) copier, original, slot));
    }

    private Object run(Frame root) throws Exception {
        frames.push(root);
        try {
            // also created or postponed by a run nested in a copier of the user, see createWaited()
            while (!root.done) {
                Frame frame = top();
                try {
                    if (frame.index < frame.originals.length) {
                        next(frame);
                    }
                    else {
                        create(frame);
                    }
                }
                catch (AbstractCopyContext.PostponedException e) {
                    postpone(frame, e.slot);
                }
            }
            return cloneOf(root);
        }
        catch (AbstractCopyContext.PostponedException e) {
            throw e;
        }
        catch (Throwable e) {
            failed(root, e);
            throw e;
        }
    }

    /**
     * Returns the clone of the root frame, which is done.
     */
    private Object cloneOf(Frame root) throws Exception {
        if (root.blocker != null) {
            giveBackAbove(root);
            throw new AbstractCopyContext.PostponedException(root.postponedSlot());
        }
        return root.clone;
    }

    /**
     * A component of the frame cannot be created now: the object is postponed. A frame below which waits for it as its
     * component is postponed when it comes up.
     */
    private void postpone(Frame frame, CloneSlot blocker) throws Exception {
        frame.done = true;
        frame.blocker = blocker;
        if (frame.slot != null) {
            context.postpone(frame.slot, blocker);
        }
    }

    /**
     * The object of the root frame is postponed: the frames above it, given while its components were being copied, are
     * not its components any more. Their objects are created later, before the frames below go on.
     */
    private void giveBackAbove(Frame root) throws Exception {
        for (Frame frame = null; frame != root && !frames.isEmpty(); ) {
            frame = frames.pop();
            if (!frame.done) {
                rest.giveBack(frame);
            }
        }
    }

    /**
     * Creates the object of the frame on top, all its components are copied.
     */
    private void create(Frame frame) throws Exception {
        frame.setActive(true);
        frame.clone = frame.copier.create(frame.original, frame.originals, frame.rules, frame.copies, context);
        frames.pop();
        frame.done = true;
        if (frame.slot != null) {
            context.createdFromValues(frame.slot, frame.clone, frame.notDeep == context.notDeepCount());
        }
        Frame outer = frame.outer;
        if (outer != null && outer == frames.peek() && outer.waitsFor(frame) && context.isSettled(frame.slot)) {
            outer.copies[outer.index++] = frame.clone;
        }
    }

    /**
     * Returns the frame on top, started, skipping the frames moved up and created, see {@link Frame#done}. The
     * objects given by the second phases are created before the frame which was copying a component when they came: the
     * component waits for them. Those which came before the frame was started are left to the frames below: they may
     * need the objects being created between, e.g. of a copier of the user which has called a nested run.
     *
     * @return the frame on top, started
     */
    private Frame top() {
        while (true) {
            Frame frame = frames.peek();
            if (frame.done) {
                frames.pop();
                continue;
            }
            if (!frame.started) {
                frame.start();
                frame.notDeep = context.notDeepCount();
                frame.given = given.count();
                given.take(frame.original);
                return frame;
            }
            // a frame started before and moved above this one may have taken what this one was given
            frame.given = Math.min(frame.given, given.count());
            if (frame.copyAgain || !given.hasSince(frame.given)) {
                return frame;
            }
            given.activateSince(frame.given, frames);
        }
    }

    /**
     * Moves to the top the frames which the holes of incomplete objects wait for, if they have not started: the
     * objects are completed after they are created. Called also by the walk which completes what a value references,
     * see {@link AbstractCopyContext#completeDeeply(CloneSlot)}.
     *
     * @param blockers slots which the holes wait for
     */
    void raiseBlockers(CloneSlot[] blockers) {
        for (CloneSlot blocker : blockers) {
            if (given.has(blocker)) {
                createFirst(blocker);
            }
        }
    }

    /**
     * Tells whether a walk which completes the component being copied by the frame on top may stop when it comes to an
     * object given to the driver, see {@link #createFirst(CloneSlot)}: the component is copied again after it. Not a
     * walk nested in a copier on the way.
     *
     * @param component slot of the value walked
     * @return {@code true} if the walk may stop and go on later
     */
    boolean mayGoOnLater(CloneSlot component) {
        return copied == component.original && nestedCopiers == 0 && context.getOwner() == null;
    }

    /**
     * Tells whether the object is given to the driver and has not been started.
     *
     * @param slot slot
     * @return {@code true} if the driver can create the object now
     */
    boolean isGiven(CloneSlot slot) {
        return given.has(slot);
    }

    /**
     * Moves the object given to the driver to the top: it is created before the component being copied is copied
     * again.
     *
     * @param slot slot of the object, see {@link #isGiven(CloneSlot)}
     */
    void createFirst(CloneSlot slot) {
        raise(given.get(slot.original));
    }

    private void raise(Frame frame) {
        given.activate(frame);
        frames.push(frame);
        raises++;
    }

    /**
     * Creates the object given to the driver, nested.
     *
     * @param slot slot of the object, see {@link #isGiven(CloneSlot)}
     * @throws Exception if copying fails
     */
    void createNow(CloneSlot slot) throws Exception {
        run(given.take(slot.original));
    }

    /**
     * Copies the next component of the frame, or starts the frame of the component.
     */
    @SuppressWarnings("unchecked")
    private void next(Frame frame) throws Exception {
        int k = frame.index;
        ValuesCopier.Rule rule = frame.rules[k];
        Object value = frame.originals[k];
        if (rule == ValuesCopier.Rule.COPY) {
            // an object created from values not created yet: started now, or given to the driver by a second phase
            // before, and then pushed to the top again if it waits under the top without having started
            CloneSlot slot = context.startFromValues(value);
            Frame component = slot != null ? new Frame((ValuesCopier<Object>) context.copierOfStarted(value), value, slot)
                : given.take(value);
            if (component != null) {
                component.outer = frame;
                frames.push(component);
                return;
            }
        }
        Object outerCopied = copied;
        CloneSlot outerOwner = copiedOwner;
        copied = value;
        copiedOwner = context.getOwner();
        int before = raises;
        try {
            frame.copy(k, context);
            // a walk which has stopped goes on after the object it needs, nothing else comes between them
            if (rule == ValuesCopier.Rule.COPY && raises == before && !context.isComplete(value)) {
                raiseBlockers(context.slotOf(value).getBlockers());
            }
            frame.copyAgain = raises != before;
        }
        finally {
            copied = outerCopied;
            copiedOwner = outerOwner;
        }
        // after the objects which came meanwhile the component is complete itself, but what it references may be not
        if (!frame.copyAgain && !given.hasSince(frame.given)) {
            frame.index++;
        }
    }

    /**
     * Creates now, nested, the object of the slot, or the objects which its holes wait for, those which the driver has
     * and the thread is not working on: a copier running nested in the current frame which does not create its object from values (a
     * copier of the user, a {@code Copyable}) gets the clones it asks for before it goes on, while the driver would
     * create the object after it. Such a copier is nested anyway.
     *
     * @param slot slot of an object which is not created, or of an incomplete object
     * @return {@code true} if an object was created
     * @throws Exception if copying fails
     */
    boolean createWaited(CloneSlot slot) throws Exception {
        if (nestedCopiers == 0) {
            return false;
        }
        if (!slot.isCreated() && createIdle(slot)) {
            return true;
        }
        // all of them, the array is a copy: a list may wait for all of its elements
        boolean created = false;
        for (CloneSlot blocker : slot.getBlockers()) {
            created |= !blocker.isCreated() && createIdle(blocker);
        }
        return created;
    }

    /**
     * Moves to the top an object which this thread waits for, if it has not started: the component being
     * copied is copied again after it, or its object is postponed. Not if a copier which cannot be suspended is running
     * nested in the component, and not until {@link #MAX_NESTED_RUNS}: until then the object is created nested.
     *
     * <p>A started frame is not moved: two frames of a reference cycle would move each other for ever.</p>
     *
     * @param slot slot
     * @return {@code true} if the thread has to give way to the object
     */
    boolean raiseIdle(CloneSlot slot) {
        if (nestedRuns < MAX_NESTED_RUNS || copied == null || nestedCopiers != 0 || context.getOwner() != copiedOwner
            || !given.has(slot)) {
            return false;
        }
        createFirst(slot);
        return true;
    }

    /**
     * The object given to the driver, not started, which another thread waits for is created by who needs it first.
     *
     * <p>The current thread does not create it now, nested: the objects up its stack may have nothing to do with it, and
     * it would take them for parts of a reference cycle with it, see
     * {@link AbstractCopyContext#scheduleCreation(CloneSlot)}.</p>
     *
     * @param slot slot of the object, see {@link #isGiven(CloneSlot)}
     * @throws Exception if copying fails
     */
    void giveBack(CloneSlot slot) throws Exception {
        rest.giveBack(given.get(slot.original));
    }

    private Frame idleFrame(Object original) {
        Frame notStarted = given.get(original);
        if (notStarted != null) {
            return notStarted;
        }
        return frames.stream().filter(frame -> frame.original == original && frame.isIdle()).findFirst().orElse(null);
    }

    /**
     * Creates now, nested, the object of the slot if the driver has it and the thread is not working on it: an object
     * given to the driver, or one of a frame, also started, which other frames came above, not up the stack.
     *
     * @param slot slot
     * @return {@code true} if the object was created or postponed
     * @throws Exception if copying fails
     */
    boolean createIdle(CloneSlot slot) throws Exception {
        Frame frame = idleFrame(slot.original);
        if (frame == null) {
            return false;
        }
        given.take(slot.original);
        if (frame.copyAgain) {
            // the walk of its component does not go on where it was suspended
            context.forgetWalks();
        }
        nestedRuns++;
        try {
            run(frame);
        }
        catch (AbstractCopyContext.PostponedException e) {
            // it waits for an object up the stack, the caller sees that the slot is not created
        }
        finally {
            nestedRuns--;
        }
        return true;
    }

    /**
     * The copying of a component of the frame on top has failed, or the creation of its object: the objects of the
     * frames of the run are not created, the objects waiting for them fail. The objects not started are not concerned.
     * The frames below, of an outer run, go on if a copier of the user between catches the failure.
     *
     * <p>The holders of an uncopyable object are the objects of the frames, the innermost first, as by the
     * recursion.</p>
     */
    private void failed(Frame root, Throwable e) throws Exception {
        Frame top = root.done ? root : frames.peek();
        context.failure(top.original, e);
        context.forgetWalks();
        for (Frame frame = null; frame != root && !root.done; ) {
            frame = frames.pop();
            if (frame.done) {
                continue;
            }
            if (!frame.started) {
                rest.giveBack(frame);
                continue;
            }
            frame.done = true;
            if (frame.slot != null) {
                if (e instanceof UncopyableObjectException) {
                    ((UncopyableObjectException) e).addHolder(frame.original.getClass());
                }
                context.failedFromValues(frame.slot);
            }
        }
    }

}
