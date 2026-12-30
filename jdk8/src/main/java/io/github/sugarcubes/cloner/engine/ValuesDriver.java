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
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;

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

    private final AbstractCopyContext context;

    /**
     * Frames of the objects whose components are being copied, the innermost first. A frame moved to the top is pushed
     * again: its occurrence under the top is skipped when it comes up, the object is created by then, see
     * {@link Frame#done}.
     */
    private final ArrayDeque<Frame> frames = new ArrayDeque<>();

    /**
     * Frames of the objects given to the driver by second phases, not active yet, by their originals.
     */
    private final IdentityHashMap<Object, Frame> deferred = new IdentityHashMap<>();

    /**
     * Originals of {@link #deferred} in the order they came. A run of the driver nested in a frame, see
     * {@link #create}, activates only those which came during it, see {@link #top()}.
     */
    private final ArrayList<Object> deferredOrder = new ArrayList<>();

    /**
     * Frames given by second phases which wait under the top of {@link #frames} and have not started, by their
     * originals: the frame on top may need them before.
     */
    private final IdentityHashMap<Object, Frame> waiting = new IdentityHashMap<>();

    /**
     * Slots of the postponed objects which may be created now, see {@link #createLater(CloneSlot)}.
     */
    private final ArrayDeque<CloneSlot> ready = new ArrayDeque<>();

    /**
     * Number of the copiers which do not create their objects from values, of the second phases and the tasks of the
     * copiers of the user, running nested in the current thread while the driver runs, see
     * {@link #createWaited(CloneSlot)}.
     */
    int nestedCopiers;

    /**
     * The component being copied by the frame on top.
     */
    private Object copied;

    /**
     * Number of the frames moved to the top, see {@link #createFirst(CloneSlot)}.
     */
    private int raises;

    private ValuesDriver(AbstractCopyContext context) {
        this.context = context;
    }

    /**
     * An object whose components are being copied.
     */
    private static final class Frame {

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
         * Number of the originals in {@link #deferredOrder} when the frame was started: those after them came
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
            active = true;
            try {
                copies[k] = ValuesCopier.copyOf(rules[k], originals[k], context);
            }
            finally {
                active = false;
            }
        }

        /**
         * Tells whether the object of the other frame is the next component, not copied yet: it could be created by a
         * nested run while this frame goes on.
         */
        boolean waitsFor(Frame component) {
            return !active && index < originals.length && originals[index] == component.original;
        }

        Frame(ValuesCopier<Object> copier, Object original, CloneSlot slot) {
            this.copier = copier;
            this.original = original;
            this.slot = slot;
            this.originals = copier.model.read(original);
            this.rules = copier.rules(originals.length);
            this.copies = new Object[originals.length];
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
            return (T) driver.run(root);
        }
        finally {
            context.setDriver(null);
            driver.leaveRest();
        }
    }

    /**
     * The object for which the driver was started is postponed: the objects which the driver has not created yet are
     * created after it. Nothing is left otherwise.
     */
    private void leaveRest() throws Exception {
        for (Frame frame : deferred.values()) {
            frame.slot.postpone(null);
            context.createLater(frame.slot);
        }
        for (CloneSlot slot : ready) {
            context.createLater(slot);
        }
    }

    /**
     * Takes a postponed object which may be created now, see
     * {@link AbstractCopyContext#postpone(CloneSlot, CloneSlot)}: it is created before the frames go on, the objects
     * of which may need it.
     *
     * @param slot slot of the object, which nobody has started
     */
    void createLater(CloneSlot slot) {
        ready.add(slot);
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
        deferred.put(original, new Frame((ValuesCopier<Object>) copier, original, slot));
        deferredOrder.add(original);
    }

    private Object run(Frame root) throws Exception {
        frames.push(root);
        try {
            while (true) {
                if (root.done) {
                    // also created or postponed by a run nested in a copier of the user, see createWaited()
                    if (root.blocker != null) {
                        giveBackAbove(root);
                        throw new AbstractCopyContext.PostponedException(root.slot != null ? root.slot : root.blocker);
                    }
                    return root.clone;
                }
                CloneSlot postponed = ready.poll();
                if (postponed != null) {
                    context.createPostponed(postponed);
                    continue;
                }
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
        }
        catch (AbstractCopyContext.PostponedException e) {
            throw e;
        }
        catch (Throwable e) {
            Frame frame = frames.peek();
            context.failure((frame != null ? frame : root).original, e);
            failed(e);
            throw e;
        }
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
                frame.done = true;
                waiting.remove(frame.original);
                frame.slot.postpone(null);
                context.createLater(frame.slot);
            }
        }
    }

    /**
     * Creates the object of the frame on top, all its components are copied.
     */
    private void create(Frame frame) throws Exception {
        frame.clone = frame.copier.create(frame.original, frame.originals, frame.rules, frame.copies, context);
        frames.pop();
        frame.done = true;
        if (frame.slot != null) {
            context.createdFromValues(frame.slot, frame.clone, frame.notDeep == context.notDeepCount());
        }
        Frame outer = frame.outer;
        if (outer != null && outer == frames.peek() && outer.waitsFor(frame)) {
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
                frame.started = true;
                frame.notDeep = context.notDeepCount();
                frame.given = deferredOrder.size();
                waiting.remove(frame.original);
                return frame;
            }
            if (frame.copyAgain || !hasGiven(frame)) {
                return frame;
            }
            pushGiven(frame);
        }
    }

    /**
     * Pushes the frames of the objects given while the components of the frame were being copied.
     */
    private void pushGiven(Frame frame) {
        List<Object> given = deferredOrder.subList(frame.given, deferredOrder.size());
        for (Object original : given) {
            Frame next = deferred.remove(original);
            if (next != null) {
                frames.push(next);
                waiting.put(original, next);
            }
        }
        given.clear();
    }

    /**
     * Tells whether objects given while the components of the frame were being copied are not active yet.
     */
    private boolean hasGiven(Frame frame) {
        for (int k = deferredOrder.size() - 1; k >= frame.given; k--) {
            if (deferred.containsKey(deferredOrder.get(k))) {
                return true;
            }
            deferredOrder.remove(k);
        }
        return false;
    }

    /**
     * Moves to the top the frames which the holes of incomplete objects wait for, if they have not started: the
     * objects are completed after they are created. Called also by the walk which completes what a value references,
     * see {@link AbstractCopyContext#completeDeeply(CloneSlot)}.
     *
     * @param blockers slots which the holes wait for
     */
    void raiseBlockers(CloneSlot[] blockers) {
        if (waiting.isEmpty() && deferred.isEmpty()) {
            return;
        }
        for (CloneSlot blocker : blockers) {
            if (isGiven(blocker)) {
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
        return deferred.containsKey(slot.original) || waiting.containsKey(slot.original);
    }

    /**
     * Moves the object given to the driver to the top: it is created before the component being copied is copied
     * again.
     *
     * @param slot slot of the object, see {@link #isGiven(CloneSlot)}
     */
    void createFirst(CloneSlot slot) {
        Frame frame = deferred.remove(slot.original);
        if (frame == null) {
            frame = waiting.get(slot.original);
        }
        else {
            waiting.put(slot.original, frame);
        }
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
        Frame frame = deferred.remove(slot.original);
        run(frame != null ? frame : waiting.remove(slot.original));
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
                : deferred.remove(value);
            if (component == null) {
                component = waiting.remove(value);
            }
            if (component != null) {
                component.outer = frame;
                frames.push(component);
                return;
            }
        }
        Object outerCopied = copied;
        copied = value;
        int before = raises;
        try {
            frame.copy(k, context);
            if (rule == ValuesCopier.Rule.COPY && !context.isComplete(value)) {
                raiseBlockers(context.slotOf(value).getBlockers());
            }
            frame.copyAgain = raises != before;
        }
        finally {
            copied = outerCopied;
        }
        // after the objects which came meanwhile the component is complete itself, but what it references may be not
        if (!frame.copyAgain && !hasGiven(frame)) {
            frame.index++;
        }
    }

    /**
     * Creates now, nested, the object of the slot, or an object which a hole of it waits for, if the driver has it and it
     * has not started: a copier running nested in the current frame which does not create its object from values (a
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
        CloneSlot[] blockers = slot.getBlockers();
        for (int k = -1; k < blockers.length; k++) {
            Object original = k < 0 ? slot.original : blockers[k].original;
            Frame frame = deferred.remove(original);
            if (frame == null) {
                // waiting under the top, a component of a frame which other frames came above, or a frame which
                // has started and which they came above, not up the stack
                waiting.remove(original);
                frame = frames.stream().filter(candidate -> candidate.original == original && candidate.slot != null
                    && !candidate.active && !candidate.done).findFirst().orElse(null);
            }
            if (frame != null) {
                if (frame.copyAgain) {
                    // the walk of its component does not go on where it was suspended
                    context.forgetWalks();
                }
                try {
                    run(frame);
                }
                catch (AbstractCopyContext.PostponedException e) {
                    // it waits for an object up the stack, the caller sees that the slot is not created
                }
                return true;
            }
        }
        return false;
    }

    /**
     * The objects of the frames are not created: the objects waiting for them fail. The holders of an uncopyable
     * object are the objects of the frames, the innermost first, as by the recursion.
     */
    private void failed(Throwable e) {
        context.forgetWalks();
        for (Frame frame; (frame = frames.poll()) != null; ) {
            if (frame.slot != null && !frame.done) {
                frame.done = true;
                if (e instanceof UncopyableObjectException) {
                    ((UncopyableObjectException) e).addHolder(frame.original.getClass());
                }
                context.failedFromValues(frame.slot);
            }
        }
        for (Frame frame : deferred.values()) {
            context.failedFromValues(frame.slot);
        }
        deferred.clear();
        deferredOrder.clear();
        waiting.clear();
        ready.clear();
    }

}
