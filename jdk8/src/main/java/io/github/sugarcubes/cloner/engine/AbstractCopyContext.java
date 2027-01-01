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
import java.util.Arrays;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;
import io.github.sugarcubes.cloner.UncopyableObjectException;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.ClassUtils;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Abstract copy context. Contains common code for the context implementations.
 *
 * <p>Every original object gets a {@link CloneSlot} which tracks whether its clone is created and completed and
 * whether somebody works on it. A second phase which meets an object being created right now subscribes to its clone
 * instead of waiting. Waiting for a slot is up to the context: in a single thread a slot which is not ready is a
 * reference cycle which cannot be copied, the parallel context waits for other threads.</p>
 *
 * @author Maxim Butov
 */
public abstract class AbstractCopyContext implements CopyContext {

    /**
     * Depth of objects created whole nested on the stack of a thread (by copy constructors, from copied values) after
     * which the creation goes on without recursion: objects created by copy constructors are created later, as the
     * second phases of two-phase copiers are, objects created from values by frames in the heap. A long chain of such
     * objects would overflow the stack.
     */
    static final int MAX_CREATION_DEPTH = 64;

    /**
     * Copier provider.
     */
    private final CopierProvider copierProvider;

    /**
     * Copying states of the original objects.
     */
    private final SlotMap clones;

    /**
     * Creates slots for {@link SlotMap#getOrCreate}; kept in a field, a lambda capturing {@code this} would be
     * allocated for every copied object.
     */
    private final Function<Object, CloneSlot> slotFactory = this::newSlot;

    /**
     * Creates the completed slot of a singleton.
     */
    @SuppressWarnings("UnnecessaryLambda")
    private static final Function<Object, CloneSlot> SINGLETON = original -> new SingleThreadCloneSlot(original, original);

    /**
     * Tasks invoked when the whole graph is copied, created on the first task.
     */
    private List<Callable<?>> afterCopy;

    /**
     * The first failure which has left a registered clone incomplete, {@code null} if none, see
     * {@link #leftIncomplete(Object, Throwable)}. Volatile: a helper thread of the parallel mode may have failed.
     */
    private volatile CopyFailure incomplete;

    /**
     * Slots of the objects postponed at least once, see {@link #postpone(CloneSlot, CloneSlot)}, {@code null} if none.
     */
    private volatile List<CloneSlot> postponed;

    /**
     * The object given to {@code clone()} until its slot exists, see {@link #registerConstants(Object[])}.
     */
    private Object root;

    /**
     * Creates context with specified copier provider, clones map and predefined cloned objects.
     *
     * @param copierProvider copier provider
     * @param slots empty slot map
     * @param clones predefined cloned objects
     */
    AbstractCopyContext(CopierProvider copierProvider, SlotMap slots, Map<Object, Object> clones) {
        this.copierProvider = copierProvider;
        this.clones = slots;
        clones.forEach((key, value) -> slots.put(new SingleThreadCloneSlot(key, value)));
    }

    /**
     * Prepares the context for the number of objects, a hint, before copying.
     *
     * @param count expected number of objects
     */
    void expect(int count) {
        clones.expect(count);
    }

    /**
     * Returns the number of objects the context knows: the copied ones, the shared constants and the predefined
     * clones, or {@code -1} if it does not count them.
     *
     * @return number of objects
     */
    int size() {
        return clones.size();
    }

    /**
     * Creates a slot for an object which is not copied yet.
     *
     * @param original original object
     * @return new slot
     */
    abstract CloneSlot newSlot(Object original);

    /**
     * Returns the slot whose second phase the current thread runs.
     *
     * @return slot or {@code null} outside a second phase
     */
    abstract CloneSlot getOwner();

    /**
     * Sets the slot whose second phase the current thread runs.
     *
     * @param owner slot or {@code null}
     */
    abstract void setOwner(CloneSlot owner);

    /**
     * Returns the last failure met by the current thread, see {@link #failure(Object, Throwable)}.
     *
     * @return failure or {@code null}
     */
    abstract CopyFailure getFailure();

    /**
     * Sets the last failure met by the current thread.
     *
     * @param failure failure
     */
    abstract void setFailure(CopyFailure failure);

    /**
     * Returns the depth of the objects created whole by the current thread, nested in each other (by copy constructors,
     * from copied values), a mutable holder; see {@link #MAX_CREATION_DEPTH}.
     *
     * @return holder of the depth
     */
    abstract int[] constructionDepth();

    /**
     * Returns the driver which creates objects created from values without recursion in the current thread, see
     * {@link ValuesDriver}.
     *
     * @return driver or {@code null}
     */
    abstract ValuesDriver getDriver();

    /**
     * Sets the driver of the current thread.
     *
     * @param driver driver or {@code null}
     */
    abstract void setDriver(ValuesDriver driver);

    /**
     * Returns the setters of fields, for the holes left by copy constructors.
     *
     * @return setters
     */
    HoleFields holeFields() {
        return copierProvider.holeFields();
    }

    @Override
    public <T> T register(T clone) {
        throw new ClonerException("Registration must be called from copy() method.");
    }

    @HotPath
    @Override
    public <T> T copy(T original) throws Exception {
        if (original == null) {
            return null;
        }

        ObjectCopier<T> copier = copierOf(original);

        // trivial cases
        if (copier == ObjectCopier.NOOP) {
            return original;
        }
        if (copier == ObjectCopier.NULL) {
            return null;
        }

        // non-trivial case
        return doClone(original, copier);
    }

    // a split adds a level of the stack for every object in the recursive mode
    @HotPath
    @Override
    @SuppressWarnings("checkstyle:NPathComplexity")
    public Object copyNow(Object original) throws Exception {
        if (original == null || getOwner() == null) {
            return copy(original);
        }
        ObjectCopier<Object> copier = copierOf(original);
        if (copier == ObjectCopier.NOOP) {
            return original;
        }
        if (copier == ObjectCopier.NULL) {
            return null;
        }
        CloneSlot slot = clones.getOrCreate(original, slotFactory);
        Object existing = slot.getClone();
        if (existing != null) {
            met(slot);
            return existing;
        }
        if (isCreatedLater(original, copier, slot) || !slot.start()) {
            // the caller subscribes to the clone
            return PENDING;
        }
        try {
            // not in a method of its own: a level of the stack for every object in the recursive mode
            return create(original, copier, slot);
        }
        catch (PostponedException e) {
            // it needs an object which the thread is creating up the stack, the caller subscribes to the clone
            return PENDING;
        }
    }

    /**
     * Beyond {@link #MAX_CREATION_DEPTH} an object which is created whole is not created nested in a second phase: an
     * object of a copy constructor is created later, by a task, an object created from values by the driver of the
     * thread, see {@link ValuesDriver}, before what waits for it.
     *
     * @return {@code true} if the object is created later
     */
    @HotPath
    private boolean isCreatedLater(Object original, ObjectCopier<Object> copier, CloneSlot slot) throws Exception {
        boolean constructor = copier instanceof ConstructorCopier;
        if ((!constructor && !(copier instanceof ValuesCopier)) || constructionDepth()[0] < MAX_CREATION_DEPTH) {
            return false;
        }
        if (constructor) {
            thenInvoke(() -> copy(original));
            return true;
        }
        ValuesDriver driver = getDriver();
        if (driver == null) {
            return false;
        }
        if (slot.start()) {
            driver.defer(original, (ValuesCopier<?>) copier, slot);
        }
        return true;
    }

    @HotPath
    @Override
    @SuppressWarnings("unchecked")
    public <T> void subscribe(T original, CloneSetter<? super T> setter) throws Exception {
        if (original == null || getOwner() == null) {
            setter.set(copy(original));
            return;
        }
        Object clone = copyNow(original);
        if (clone != PENDING) {
            setter.set((T) clone);
            return;
        }
        clone = subscribePending(original, (CloneSetter<Object>) setter);
        if (clone != null) {
            setter.set((T) clone);
        }
    }

    /**
     * Subscribes the owner slot to the clone of the object after {@link #copyNow(Object)} has returned
     * {@link #PENDING} for it. If the clone has been created meanwhile (by another thread), returns it and does not
     * call the setter.
     *
     * @param original original object
     * @param setter setter of the clone
     * @return the clone if it already exists, otherwise {@code null}
     */
    Object subscribePending(Object original, CloneSetter<Object> setter) {
        CloneSlot owner = getOwner();
        CloneSlot slot = clones.get(original);
        owner.addHole(slot);
        // the owner counts as complete when the hole is filled: a copier which needs complete values waits for the
        // object of the hole too, which another thread may still be filling then
        met(slot);
        Object clone = slot.subscribe(new CloneSlot.Subscription(owner, setter));
        if (clone != null) {
            // the owner's second phase runs in the current thread, it is not completed by this
            owner.holeFilled(slot);
        }
        return clone;
    }

    /**
     * {@inheritDoc}
     *
     * <p>The clone is complete together with the objects it references, except those which wait for an object being
     * created by the current thread (a reference cycle): a constructor of a record may read its components through.
     * Here the recursive mode, which completes every object when it creates it; the other modes complete the objects
     * created and the incomplete objects met while the clone is copied, see {@link #met(CloneSlot)}.</p>
     */
    @HotPath
    @Override
    public <T> T copyComplete(T original) throws Exception {
        T clone = copy(original);
        if (clone != null && clone != original) {
            completeSlot(slotOf(original));
        }
        return clone;
    }

    /**
     * Returns the slot of an original which is copied or being copied.
     *
     * @param original original object
     * @return slot
     */
    CloneSlot slotOf(Object original) {
        return clones.get(original);
    }

    /**
     * Completes the object of the slot: runs its second phase, creates the objects whose creation is a task which
     * has not run yet, waits for the other threads; leaves it incomplete if it waits for an object being created by
     * the current thread.
     *
     * @param slot slot of a created object
     * @throws Exception if copying fails
     */
    void completeSlot(CloneSlot slot) throws Exception {
        while (!slot.isCompleted()) {
            if (runSecondPhase(slot, slot.original)) {
                continue;
            }
            CloneSlot unstarted = SlotDependencies.unstartedBlocker(slot);
            if (unstarted != null) {
                if (!isGivenToDriver(unstarted)) {
                    createPostponed(unstarted);
                }
                continue;
            }
            ValuesDriver driver = getDriver();
            if (driver != null && driver.createWaited(slot)) {
                continue;
            }
            if (!await(slot, slot.original, CloneSlot::isCompleted)) {
                // waits for an object being created by the current thread
                return;
            }
        }
    }

    /**
     * Completes the object met by a walk, as {@link #completeSlot(CloneSlot)} does, but only the object itself: the walk
     * comes to the objects which it waits for one by one, see {@link Regions}. In a context of a single thread.
     *
     * @param slot slot of the object
     * @throws Exception if copying fails
     */
    void completeSlotOfWalk(CloneSlot slot) throws Exception {
        while (!slot.isCompleted() && !isNeverCreated(slot)) {
            if (runSecondPhase(slot, slot.original)) {
                continue;
            }
            if (slot.isUnstarted() && !slot.isPostponed()) {
                if (!isGivenToDriver(slot)) {
                    createPostponed(slot);
                }
                continue;
            }
            ValuesDriver driver = getDriver();
            if ((driver == null || !driver.createWaited(slot)) && !await(slot, slot.original, CloneSlot::isCompleted)) {
                // waits for an object being created by the current thread, or for one which the walk comes to
                return;
            }
        }
    }

    /**
     * Beyond {@link #MAX_CREATION_DEPTH} an object created from values which nobody has started, postponed before, is
     * given to the driver, as in {@link #copyNow(Object)}, not created nested: the walk or the frame which needs it goes
     * on after it. A copier of the user which runs nested needs it at once.
     */
    boolean isGivenToDriver(CloneSlot slot) {
        ValuesDriver driver = getDriver();
        if (driver == null || driver.nestedCopiers != 0 || constructionDepth()[0] < MAX_CREATION_DEPTH) {
            return false;
        }
        ObjectCopier<Object> copier = copierOf(slot.original);
        if (!(copier instanceof ValuesCopier)) {
            return false;
        }
        if (slot.start()) {
            driver.defer(slot.original, (ValuesCopier<?>) copier, slot);
        }
        return true;
    }

    /**
     * Completes the objects which the completed object references, also those copied before and waiting in the queue
     * or in other threads: a record may read through its component, e.g. the elements of a list created when the list
     * was filled, before the record. Walks the originals reachable from the object, see {@link References}, without
     * recursion, and completes the incomplete ones; an object which waits for an object being created up the stack (a
     * reference cycle) stays incomplete, as in {@link #completeSlot(CloneSlot)}. Every object walked from which no
     * incomplete object is reachable is known deeply complete and is not walked again: e.g. the records of the lines
     * of an order, which reference the order while the list of the lines is being filled, do not walk what the
     * order references again. The contexts of one thread do it by one search for all the values, see {@link Regions}.
     *
     * @param start slot of a completed object
     * @throws Exception if copying fails
     */
    void completeDeeply(CloneSlot start) throws Exception {
        References references = copierProvider.references();
        if (references == null) {
            return;
        }
        Walk walk = new Walk(start);
        for (int k = 0; k < walk.slots.size(); k++) {
            CloneSlot slot = walk.slots.get(k);
            if (!slot.isCompleted()) {
                completeUnlessNeverCreated(slot);
            }
            if (walk.walksReferences(k)) {
                walk.from = k;
                references.forEach(slot, copierOfStarted(slot.original), walk);
            }
        }
        walk.markDeeplyCompleted();
    }

    /**
     * Completes the object met by a walk unless its creation has failed or fails meanwhile, see
     * {@link #isNeverCreated(CloneSlot)}.
     */
    private void completeUnlessNeverCreated(CloneSlot slot) throws Exception {
        try {
            completeSlot(slot);
        }
        catch (DependencyFailedException e) {
            if (!isNeverCreated(slot)) {
                throw e;
            }
        }
    }

    /**
     * Tells whether the object has no clone and never gets one: its creation has failed. If the copy goes on, a copier
     * of the user has caught the failure, and no object of the clone references it.
     *
     * @param slot slot
     * @return {@code true} if the creation has failed
     */
    static boolean isNeverCreated(CloneSlot slot) {
        return slot.isFailed() && !slot.isCreated();
    }

    /**
     * Returns the references of the originals, see {@link CopierProvider#references()}.
     *
     * @return references, {@code null} if they are not known
     */
    References references() {
        return copierProvider.references();
    }

    /**
     * An object which a walk waits for is created or completed by the current thread, see
     * {@link CloneSlot#waitedByWalk()}.
     *
     * @param slot slot of the object
     */
    void doneForWalk(CloneSlot slot) {
    }

    /**
     * What the walks of the current thread have found does not hold any more, e.g. after a failure.
     */
    void forgetWalks() {
    }

    /**
     * The objects walked by {@link #completeDeeply(CloneSlot)}, in the order they are met, and the references between
     * them.
     */
    private final class Walk implements Consumer<Object> {

        private static final int INITIAL_REFERENCES = 16;

        final List<CloneSlot> slots = new ArrayList<>();

        private final IdentityHashMap<Object, Integer> indexes = new IdentityHashMap<>();

        /**
         * Pairs of indexes: an object, then an object it references.
         */
        private int[] references = new int[INITIAL_REFERENCES];

        private int referenceCount;

        private final BitSet notDeep = new BitSet();

        /**
         * Index of the object whose references are being collected.
         */
        int from;

        Walk(CloneSlot start) {
            slots.add(start);
            indexes.put(start.original, 0);
        }

        @Override
        public void accept(Object original) {
            CloneSlot slot = original != null ? clones.get(original) : null;
            if (slot == null || slot.isDeeplyCompleted()) {
                return;
            }
            Integer index = indexes.get(original);
            if (index == null) {
                index = slots.size();
                indexes.put(original, index);
                slots.add(slot);
            }
            if (referenceCount == references.length) {
                references = Arrays.copyOf(references, references.length * 2);
            }
            references[referenceCount++] = from;
            references[referenceCount++] = index;
        }

        /**
         * Tells whether the references of the object are walked: of a complete one, and of an incomplete one whose
         * second phase has run and which waits for a hole, e.g. of an object given to the driver by the second phase,
         * which has allocated other objects of it to complete. Not of an object whose second phase is running up the
         * stack: it is in a reference cycle with the value, and the objects it has met so far would be walked by every
         * value of the cycle again. An incomplete object is not deep.
         *
         * @param index index of the object
         * @return {@code true} if the references are walked
         */
        boolean walksReferences(int index) {
            CloneSlot slot = slots.get(index);
            if (slot.isCompleted()) {
                return true;
            }
            if (isNeverCreated(slot)) {
                return false;
            }
            notDeep.set(index);
            ValuesDriver driver = getDriver();
            if (driver != null) {
                // a record it waits for, given to the driver, is created before the value
                driver.raiseBlockers(slot.getBlockers());
            }
            return slot.getClone() != null && !slot.isBusyByCurrentThread();
        }

        /**
         * Marks deeply complete the objects from which no incomplete object is reachable: follows the references back
         * from the incomplete objects.
         */
        void markDeeplyCompleted() {
            if (!notDeep.isEmpty()) {
                spreadNotDeep();
            }
            for (int k = notDeep.nextClearBit(0); k < slots.size(); k = notDeep.nextClearBit(k + 1)) {
                slots.get(k).deeplyCompleted();
            }
        }

        /**
         * Marks not deep every object from which an object not deep is reachable.
         */
        private void spreadNotDeep() {
            int count = slots.size();
            // the objects which reference an object k are referrers[first[k]] to referrers[first[k + 1] - 1]
            int[] first = new int[count + 1];
            for (int k = 1; k < referenceCount; k += 2) {
                first[references[k] + 1]++;
            }
            for (int k = 0; k < count; k++) {
                first[k + 1] += first[k];
            }
            int[] referrers = new int[referenceCount / 2];
            int[] next = Arrays.copyOf(first, count);
            for (int k = 0; k < referenceCount; k += 2) {
                referrers[next[references[k + 1]]++] = references[k];
            }
            ArrayDeque<Integer> queue = new ArrayDeque<>();
            notDeep.stream().forEach(queue::add);
            for (Integer index; (index = queue.poll()) != null; ) {
                for (int k = first[index]; k < first[index + 1]; k++) {
                    int referrer = referrers[k];
                    if (!notDeep.get(referrer)) {
                        notDeep.set(referrer);
                        queue.add(referrer);
                    }
                }
            }
        }

    }

    /**
     * An object is met again, or created by a copy constructor which left holes: while a copier needs complete
     * values, see {@link #copyComplete(Object)}, it is completed for it if it is not complete yet. Nothing to do in
     * the recursive mode, where an incomplete object is being completed up the stack.
     *
     * @param slot slot of the object
     */
    @HotPath
    void met(CloneSlot slot) {
    }

    @HotPath
    @Override
    public boolean isComplete(Object original) {
        CloneSlot slot = original != null ? clones.get(original) : null;
        return slot == null || slot.isCompleted();
    }

    /**
     * Complex copying which must return non-null and non-original object.
     *
     * @param <T> object type
     * @param original original object
     * @param copier object copier
     * @return copy of the original object
     * @throws Exception if something went wrong
     */
    @HotPath
    @SuppressWarnings("unchecked")
    protected <T> T doClone(T original, ObjectCopier<T> copier) throws Exception {
        CloneSlot slot = clones.getOrCreate(original, slotFactory);
        while (true) {
            Object existing = slot.getClone();
            if (existing != null) {
                // maybe created by another thread, which may still be filling it
                met(slot);
                return (T) existing;
            }
            if (slot.start()) {
                return create(original, copier, slot);
            }
            if (!await(slot, original, CloneSlot::isCreated) && !createdByDriver(slot)) {
                throw new PostponedException(slot);
            }
        }
    }

    /**
     * Creates the object now, or an object which it waits for, if the driver of the thread has it, see
     * {@link ValuesDriver#createWaited(CloneSlot)}.
     *
     * @return {@code true} if an object is created
     */
    private boolean createdByDriver(CloneSlot slot) throws Exception {
        ValuesDriver driver = getDriver();
        return driver != null && driver.createWaited(slot);
    }

    /**
     * An object cannot be created now: it needs an object which the thread is creating up the stack, a reference
     * cycle, or one postponed itself. It gives way: it is created again when the clone of the other one exists. Until
     * then what references it waits by a hole, as for any object being created; what needs its clone at once is
     * postponed too, up to a second phase, which goes on without it.
     *
     * <p>So a cycle is refused only if every object of it needs another one ready, see {@link #checkPostponed()}. An
     * object whose copier has registered the clone and asks for the next value after it cannot give way.</p>
     *
     * @param slot slot of the object, started by the current thread
     * @param blocker slot of the object which it needs
     * @return exception for those who need the clone of the object at once
     * @throws Exception if the object cannot be created again
     */
    PostponedException postpone(CloneSlot slot, CloneSlot blocker) throws Exception {
        if (slot.isCreated()) {
            throw cycle(blocker.original);
        }
        synchronized (this) {
            if (postponed == null) {
                postponed = new ArrayList<>();
            }
            postponed.add(slot);
        }
        slot.postpone(blocker);
        if (slot.isWaitedByWalk()) {
            // the walk has met the object while it was being created: now it needs the other one
            doneForWalk(slot);
        }
        if (!blocker.awaitedBy(slot)) {
            // created by another thread meanwhile
            slot.holeFilled(blocker);
            createLater(slot);
        }
        return new PostponedException(slot);
    }

    /**
     * The clone of an object which others wait for exists: the walk goes on, the postponed objects are created.
     *
     * @param slot slot of the created object
     * @throws Exception if copying fails
     */
    private void awaitedIsCreated(CloneSlot slot) throws Exception {
        if (slot.isWaitedByWalk()) {
            doneForWalk(slot);
        }
        for (CloneSlot waiting : slot.takePostponed()) {
            waiting.holeFilled(slot);
            createLater(waiting);
        }
    }

    /**
     * The postponed object may be created now: it is created by what needs it first, or later.
     *
     * @param slot slot of the object, which nobody has started
     * @throws Exception if copying fails
     */
    void createLater(CloneSlot slot) throws Exception {
        if (slot.isWaitedByWalk()) {
            doneForWalk(slot);
        }
        scheduleCreation(slot);
    }

    /**
     * Schedules the creation of a postponed object, see {@link #createPostponed(CloneSlot)}, for the case that nothing
     * needs it before.
     *
     * <p>An object is created nested only in the creation of those which need it, directly or through others. If it
     * references an object being created up the stack, the two are then in a reference cycle, and it is created though
     * the other one is not complete. Nested in the creation of an object which does not need it, it would be taken for a
     * part of a cycle and get an incomplete component.</p>
     *
     * @param slot slot of the object
     * @throws Exception if copying fails
     */
    abstract void scheduleCreation(CloneSlot slot) throws Exception;

    /**
     * Schedules the creation of a postponed object after everything else.
     *
     * @param slot slot of the object, which nobody has started
     * @throws Exception if copying fails
     */
    void scheduleLast(CloneSlot slot) throws Exception {
        scheduleCreation(slot);
    }

    /**
     * Creates the postponed object, unless it is created already or has to be postponed again.
     *
     * @param slot slot of the object
     * @return {@code null}
     * @throws Exception if copying fails
     */
    Object createPostponed(CloneSlot slot) throws Exception {
        if (isNeverCreated(slot)) {
            // what needed it before has caught the failure
            return null;
        }
        try {
            copy(slot.original);
        }
        catch (PostponedException e) {
            // it waits for another object now
        }
        return null;
    }

    /**
     * After the copy nothing which the clone may reference is left incomplete.
     *
     * @throws Throwable the failure caught by a copier, as if it had not been caught
     */
    private void checkCopied() throws Throwable {
        CopyFailure first = incomplete;
        if (first != null) {
            throw first.toThrow();
        }
        checkPostponed();
    }

    /**
     * After the copy all postponed objects are created, or they wait for each other: a reference cycle whose every
     * object needs another one ready. The failure of one which was not created for another reason has been caught.
     */
    private synchronized void checkPostponed() {
        if (postponed == null) {
            return;
        }
        for (CloneSlot slot : postponed) {
            if (!slot.isCreated() && !slot.isFailed()) {
                throw cycle(slot.original);
            }
        }
        postponed = null;
    }

    /**
     * Tells whether nothing which the created object references can be completed more now: it is deeply complete, or
     * waits only for objects being created. If objects were postponed, one of them may be possible to create after the
     * object.
     *
     * @param slot slot of an object created from complete values
     * @return {@code true} if the object needs no walk before it is used
     */
    boolean isSettled(CloneSlot slot) {
        return slot.isDeeplyCompleted() || postponed == null;
    }

    /**
     * Returns what the context borrowed from its cloner, after the copy.
     */
    void release() {
    }

    /**
     * Registers the constants of the type as singletons before the first object of the type is copied, unless they
     * are copied already: a constant met before is a copy, and stays the clone of the original. Registered once per
     * type and context, by {@link #copierOf(Object)} when it chooses a copier which copies; concurrent registrations
     * of the same type register the same singletons.
     *
     * @param type type of an object being copied
     */
    abstract void registerConstants(Class<?> type);

    /**
     * Registers the constants of the type as singletons, see {@link #registerConstants(Class)}.
     *
     * @param type type of an object being copied
     */
    void registerConstantsOf(Class<?> type) {
        registerConstants(constantsOf(type));
    }

    /**
     * Returns the constants of the type, see {@link CopierProvider#constantsOf(Class)}.
     *
     * @param type type of an object being copied
     * @return constants
     */
    Object[] constantsOf(Class<?> type) {
        return copierProvider.constantsOf(type);
    }

    /**
     * Tells whether the context may keep the constants of the type, see {@link CopierProvider#keepsConstants(Class)}.
     *
     * @param type type of an object being copied
     * @return {@code true} if the constants will not change
     */
    boolean keepsConstants(Class<?> type) {
        return copierProvider.keepsConstants(type);
    }

    /**
     * Registers the constants as singletons, see {@link #registerConstants(Class)}, but not the object given to
     * {@code clone()}: the caller asks for a copy of it. A constant of the JDK is shared even then, the JDK compares it by
     * identity.
     *
     * @param constants constants of a type
     */
    void registerConstants(Object[] constants) {
        for (Object constant : constants) {
            if (constant != root || ClassUtils.isJdkClass(constant.getClass())) {
                clones.getOrCreate(constant, SINGLETON);
            }
        }
    }

    /**
     * Returns the copier of the object; if it copies (neither {@link ObjectCopier#NOOP} nor {@link ObjectCopier#NULL}),
     * the constants of the type are registered, see {@link #registerConstants(Class)}.
     *
     * @param <T> type of the object
     * @param original original object
     * @return copier
     * @throws UncopyableObjectException if the type of the object is not copied and the object has no clone
     */
    @HotPath
    <T> ObjectCopier<T> copierOf(T original) {
        ObjectCopier<T> copier = copierProvider.findCopier(original);
        if (copier instanceof ChoosingCopier) {
            copier = choose(original, (ChoosingCopier<T>) copier);
        }
        if (copier instanceof UncopyableCopier) {
            refuseUnlessCloned(original, (UncopyableCopier) (ObjectCopier<?>) copier);
        }
        else if (copier != ObjectCopier.NOOP && copier != ObjectCopier.NULL) {
            registerConstants(original.getClass());
        }
        return copier;
    }

    /**
     * Returns the copier chosen for the object. If the choice takes time and the object is copied or being copied
     * already, the copier only tells that the object is not shared: the context finds its slot.
     *
     * @param <T> type of the object
     * @param original original object
     * @param copier copier of the type, which chooses
     * @return copier
     */
    @HotPath("every array and immutable collection")
    @SuppressWarnings("unchecked")
    final <T> ObjectCopier<T> choose(T original, ChoosingCopier<T> copier) {
        if (copier.readsOriginal()) {
            CloneSlot slot = clones.get(original);
            if (slot != null && !slot.isUnstarted()) {
                return (ObjectCopier<T>) ObjectChoices.PREDEFINED;
            }
        }
        return copier.choose(original);
    }

    /**
     * Returns the copier of an object which has a slot already, see {@link #choose(Object, ChoosingCopier)}.
     *
     * @param <T> type of the object
     * @param original original object of a slot
     * @return copier which has created or creates the clone
     */
    <T> ObjectCopier<T> copierOfStarted(T original) {
        ObjectCopier<T> copier = copierOf(original);
        return copier == ObjectChoices.PREDEFINED ? copierProvider.getCopier(original) : copier;
    }

    /**
     * An object of a type which is not copied may have a clone without copying: a predefined one, or itself if it is a
     * singleton or a constant of a class copied before.
     *
     * @throws UncopyableObjectException if the object has no clone
     */
    private void refuseUnlessCloned(Object original, UncopyableCopier copier) {
        CloneSlot slot = clones.get(original);
        if (slot == null || slot.getClone() == null) {
            throw copier.refusal();
        }
    }

    /**
     * Returns the copier of every object of the type, see {@link CopierProvider#typeCopier(Class)}.
     *
     * @param type type
     * @return copier or {@code null} if it is chosen per object
     */
    ObjectCopier<?> typeCopier(Class<?> type) {
        return copierProvider.typeCopier(type);
    }

    @HotPath
    private <T> T create(T original, ObjectCopier<T> chosen, CloneSlot slot) throws Exception {
        try {
            // first: almost all objects, the checks below are for the others
            if (chosen instanceof TwoPhaseObjectCopier) {
                return createTwoPhase(original, (TwoPhaseObjectCopier<T>) chosen, slot);
            }
            // being created when the copier was looked up, and postponed then
            ObjectCopier<T> copier = chosen == ObjectChoices.PREDEFINED ? copierOfStarted(original) : chosen;
            if (copier instanceof ConstructorCopier) {
                return createByConstructor(original, (ConstructorCopier<T>) copier, slot);
            }
            return copier instanceof TwoPhaseObjectCopier
                ? createTwoPhase(original, (TwoPhaseObjectCopier<T>) copier, slot)
                : createSinglePhase(original, copier, slot);
        }
        catch (PostponedException e) {
            throw postponed(slot, e);
        }
        catch (Throwable e) {
            throw failedToCreate(chosen, slot, e);
        }
        finally {
            failSubscriptions(slot.release(false));
        }
    }

    private PostponedException postponed(CloneSlot slot, PostponedException e) throws Exception {
        try {
            return postpone(slot, e.slot);
        }
        catch (Throwable failure) {
            throw failedToCreate(null, slot, failure);
        }
    }

    /**
     * The creation of the object has failed. If its copier has registered the clone, other objects may reference it.
     */
    private Exception failedToCreate(ObjectCopier<?> copier, CloneSlot slot, Throwable e) throws Exception {
        Throwable failure = copier instanceof ConstructorCopier ? explain(slot, e) : e;
        failure(slot.original, failure);
        if (slot.isCreated() && !slot.isCompleted()) {
            leftIncomplete(slot.original, failure);
        }
        releaseFailed(slot);
        return toException(failure);
    }

    /**
     * The object is never created: the objects which wait for its clone by a hole fail, the postponed ones, if the copy
     * goes on, ask for it again and learn of the failure as if they had asked now.
     */
    private void releaseFailed(CloneSlot slot) throws Exception {
        failSubscriptions(slot.release(false));
        if (slot.isWaitedByWalk()) {
            doneForWalk(slot);
        }
        for (CloneSlot waiting : slot.takePostponed()) {
            waiting.holeFilled(slot);
            if (waiting.isWaitedByWalk()) {
                doneForWalk(waiting);
            }
            scheduleLast(waiting);
        }
    }

    /**
     * The second phase of the copying has failed.
     */
    private Exception failedToFill(CloneSlot slot, Throwable e) {
        if (e instanceof UncopyableObjectException) {
            ((UncopyableObjectException) e).addHolder(slot.original.getClass());
        }
        Throwable failure = UserCopiers.isOfUser(slot.getCopier()) ? e : explain(slot, e);
        failure(slot.original, failure);
        leftIncomplete(slot.original, failure);
        return toException(failure);
    }

    /**
     * Names the field if a clone does not fit it, see {@link FieldMismatch}.
     */
    private Throwable explain(CloneSlot slot, Throwable e) {
        return e instanceof ClassCastException ? FieldMismatch.explain(this, slot, (ClassCastException) e) : e;
    }

    private static Exception toException(Throwable e) {
        if (e instanceof Error) {
            throw (Error) e;
        }
        return e instanceof Exception ? (Exception) e : new ClonerException(e);
    }

    @HotPath
    @SuppressWarnings("unchecked")
    private <T> T createTwoPhase(T original, TwoPhaseObjectCopier<T> copier, CloneSlot slot) throws Exception {
        T clone = checkClone(original, copier.allocate(original));
        notifySubscriptions(slot, clone, slot.created(clone, (TwoPhaseObjectCopier<Object>) copier));
        scheduleSecondPhase(slot);
        return clone;
    }

    /**
     * Schedules the second phase of the slot, see {@link #thenInvoke(Callable)}.
     *
     * @param slot slot of an object created by its first phase
     * @throws Exception if the second phase runs at once and fails
     */
    @HotPath
    void scheduleSecondPhase(CloneSlot slot) throws Exception {
        thenInvoke(() -> runSecondPhase(slot, slot.original));
    }

    /**
     * Runs the code of the user which asks for clones and needs them before it goes on: nested in the frame of the
     * driver, if it runs, see {@link ValuesDriver#createWaited(CloneSlot)}.
     *
     * @param code second phase of a copier of the user, or a task registered by a copier, see
     *     {@link #runTask(Object, Callable)}
     * @return result of the code
     * @throws Exception if the code fails
     */
    // the exception only tells which object is needed, it has no stack trace
    @SuppressWarnings("PMD.PreserveStackTrace")
    Object runNested(Callable<?> code) throws Exception {
        ValuesDriver driver = getDriver();
        if (driver != null) {
            driver.nestedCopiers++;
        }
        try {
            return code.call();
        }
        catch (PostponedException e) {
            // the code has run up to here and does not run again
            throw cycle(e.slot.original);
        }
        finally {
            if (driver != null) {
                driver.nestedCopiers--;
            }
        }
    }

    /**
     * Runs the task registered by a copier of the user. If it fails, the clone which it fills stays incomplete.
     *
     * @param original original object of the copier
     * @param task task
     * @return result of the task
     * @throws Exception if the task fails
     */
    Object runTask(Object original, Callable<?> task) throws Exception {
        try {
            return runNested(task);
        }
        catch (Throwable e) {
            failure(original, e);
            leftIncomplete(original, e);
            throw e;
        }
    }

    /**
     * Creates the clone by its copy constructor, which registers the clone and copies the fields: it is the second
     * phase of the clone, holes of reference cycles are filled later.
     */
    @HotPath
    private <T> T createByConstructor(T original, ConstructorCopier<T> copier, CloneSlot slot) throws Exception {
        CloneSlot owner = getOwner();
        setOwner(slot);
        int[] depth = constructionDepth();
        depth[0]++;
        try {
            RegistrationContext registration = new RegistrationContext(this, original, slot);
            T clone = checkClone(original, copier.construct(original, registration));
            registration.check(clone);
            registration.subscribeHoles();
            slot.secondPhaseDone();
            if (slot.isWaitedByWalk()) {
                doneForWalk(slot);
            }
            // a hole of a deferred copy constructor
            met(slot);
            return clone;
        }
        catch (UncopyableObjectException e) {
            e.addHolder(original.getClass());
            throw e;
        }
        finally {
            depth[0]--;
            setOwner(owner);
        }
    }

    @HotPath
    private <T> T createSinglePhase(T original, ObjectCopier<T> copier, CloneSlot slot) throws Exception {
        // a single-phase copier gets clones at once, it has no second phase to complete later
        CloneSlot owner = getOwner();
        setOwner(null);
        // an object created from values whose components all are deeply complete is deeply complete too
        int notDeep = copier instanceof ValuesCopier ? notDeepCount() : -1;
        // another copier is nested in the frame of the driver, if it runs, see ValuesDriver.createWaited()
        ValuesDriver driver = notDeep < 0 ? getDriver() : null;
        if (driver != null) {
            driver.nestedCopiers++;
        }
        try {
            RegistrationContext registration = new RegistrationContext(this, original, slot);
            T clone = checkClone(original, copier.copy(original, registration));
            registration.check(clone);
            slot.completed();
            if (slot.isAwaited()) {
                awaitedIsCreated(slot);
            }
            if (notDeep >= 0 && notDeep == notDeepCount()) {
                slot.deeplyCompleted();
            }
            return clone;
        }
        catch (UncopyableObjectException e) {
            e.addHolder(original.getClass());
            throw e;
        }
        finally {
            if (driver != null) {
                driver.nestedCopiers--;
            }
            setOwner(owner);
        }
    }

    /**
     * Starts the creation of an object created from values, a component of another one, by the current thread without
     * recursion, see {@link ValuesCopier}.
     *
     * @param original original object
     * @return slot of the object started by the current thread, {@code null} if the object is not created from
     *     values, or it is copied, or another thread or a copier up the stack is creating it
     */
    CloneSlot startFromValues(Object original) {
        if (original == null || !(copierOf(original) instanceof ValuesCopier)) {
            return null;
        }
        CloneSlot slot = clones.getOrCreate(original, slotFactory);
        return slot.getClone() == null && slot.start() ? slot : null;
    }

    /**
     * Registers the clone of an object created from values without recursion, as {@link #createSinglePhase} does.
     *
     * @param slot slot started by {@link #startFromValues(Object)}
     * @param clone clone
     * @param deep whether all its components are deeply complete
     * @throws Exception if a subscriber fails
     */
    void createdFromValues(CloneSlot slot, Object clone, boolean deep) throws Exception {
        if (!register(slot, clone)) {
            throw Checks.mustNotHappen();
        }
        slot.completed();
        if (slot.isAwaited()) {
            awaitedIsCreated(slot);
        }
        if (deep) {
            slot.deeplyCompleted();
        }
    }

    /**
     * Returns the number of the copies of complete values by the current thread which ended with the value not known
     * deeply complete, see {@link #copyComplete(Object)}: an object created from values is deeply complete if the
     * number does not change while its components are copied.
     *
     * @return number
     */
    @HotPath
    abstract int notDeepCount();

    /**
     * The object created from values without recursion is not created: the objects waiting for it fail.
     *
     * @param slot slot started by {@link #startFromValues(Object)}
     * @throws Exception if the objects waiting for it cannot be scheduled
     */
    void failedFromValues(CloneSlot slot) throws Exception {
        releaseFailed(slot);
    }

    @HotPath
    private static <T> T checkClone(T original, T clone) {
        if (clone == null) {
            throw new ClonerException(String.format("Non-null clone expected for %s.", describe(original)));
        }
        return clone;
    }

    /**
     * Registers the clone created by a single-phase copier, see {@link RegistrationContext}.
     *
     * @param slot slot
     * @param clone clone
     * @return {@code false} if the clone is already registered
     * @throws Exception if a subscriber fails
     */
    @HotPath
    boolean register(CloneSlot slot, Object clone) throws Exception {
        List<CloneSlot.Subscription> subscriptions = slot.register(clone);
        if (subscriptions == null) {
            return false;
        }
        notifySubscriptions(slot, clone, subscriptions);
        return true;
    }

    /**
     * Passes the clone to the subscribers; subscribers which have not got it because of an exception fail.
     */
    @HotPath
    private void notifySubscriptions(CloneSlot slot, Object clone, List<CloneSlot.Subscription> subscriptions)
        throws Exception {
        if (subscriptions.isEmpty()) {
            return;
        }
        int notified = 0;
        try {
            for (CloneSlot.Subscription subscription : subscriptions) {
                subscription.setter.set(clone);
                subscription.owner.holeFilled(slot);
                notified++;
            }
        }
        catch (Throwable e) {
            throw failedToNotify(slot, subscriptions.subList(notified, subscriptions.size()), e);
        }
    }

    /**
     * The first of the subscribers has not accepted the clone.
     */
    private Exception failedToNotify(CloneSlot slot, List<CloneSlot.Subscription> subscriptions, Throwable e) {
        CloneSlot owner = subscriptions.get(0).owner;
        boolean ofUser = owner.getCopier() == null || UserCopiers.isOfUser(owner.getCopier());
        Throwable failure = ofUser ? e : explain(owner, e);
        failure(slot.original, failure);
        failSubscriptions(subscriptions);
        return toException(failure);
    }

    /**
     * The owners never get the clone, because of the last failure: they stay incomplete.
     */
    @HotPath
    private void failSubscriptions(List<CloneSlot.Subscription> subscriptions) {
        for (CloneSlot.Subscription subscription : subscriptions) {
            subscription.owner.fail();
            // the stack may have overflowed before the failure was remembered
            CopyFailure known = getFailure();
            leftIncomplete(subscription.owner.original, known != null ? known.cause : failed(subscription.owner.original));
        }
    }

    /**
     * Runs the second phase of the copying in the current thread unless another thread has taken it.
     *
     * @param slot slot
     * @param original original object of the slot
     * @return {@code true} if the second phase has been run by the current thread
     * @throws Exception if something went wrong
     */
    @HotPath
    boolean runSecondPhase(CloneSlot slot, Object original) throws Exception {
        if (!slot.claimSecondPhase()) {
            return false;
        }
        CloneSlot owner = getOwner();
        setOwner(slot);
        try {
            slot.getCopier().deepCopy(original, slot.getClone(), this);
            slot.secondPhaseDone();
            if (slot.isWaitedByWalk()) {
                doneForWalk(slot);
            }
        }
        catch (Throwable e) {
            throw failedToFill(slot, e);
        }
        finally {
            setOwner(owner);
            slot.release(false);
        }
        return true;
    }

    /**
     * Learns of a failure of a copy, before the slot of the object is marked failed and the objects waiting for it
     * fail with {@link #failed(Object)}. Remembers the type of the object which has failed first, for the message; of
     * the last failure of the thread: the exception which leaves the thread is the last one it has met.
     *
     * @param original original object
     * @param e failure
     */
    void failure(Object original, Throwable e) {
        CopyFailure known = getFailure();
        if (known == null || known.cause != e) {
            setFailure(new CopyFailure(original, e));
        }
    }

    /**
     * Learns of a failure which leaves the registered clone of the object incomplete. Other objects may reference the
     * clone already, so the copy fails at its end even if a copier of the user catches the failure, see
     * {@link #checkCopied()}.
     *
     * @param original original object
     * @param e failure
     */
    private void leftIncomplete(Object original, Throwable e) {
        CopyFailure known = incomplete;
        if (known == null || known.isDependency()) {
            incomplete = new CopyFailure(original, e);
        }
    }

    /**
     * Returns the exception thrown by {@code clone()} for an exception which leaves the current thread, with the type of
     * the object which could not be copied.
     *
     * @param e exception
     * @return exception, the given one if it is one of the cloner, an error or not a failure of a copier
     */
    Throwable toThrow(Throwable e) {
        CopyFailure known = getFailure();
        return known != null && known.cause == e ? known.toThrow() : e;
    }

    /**
     * Waits until the slot is ready or its second phase can be claimed.
     *
     * @param slot slot
     * @param original original object of the slot
     * @param ready readiness of the slot
     * @return {@code false} if waiting would never end because of a reference cycle
     * @throws Exception if the waiting thread is interrupted, or copying an object it waits for fails
     */
    abstract boolean await(CloneSlot slot, Object original, Predicate<CloneSlot> ready) throws Exception;

    /**
     * Exception for an original whose copying has failed in another place.
     *
     * @param original original object
     * @return exception
     */
    static ClonerException failed(Object original) {
        return new DependencyFailedException(String.format("Copying of %s failed.", describe(original)));
    }

    /**
     * Failure of a copy because an object it needs has failed in another place: not the cause.
     */
    static final class DependencyFailedException extends ClonerException {

        private static final long serialVersionUID = 1L;

        DependencyFailedException(String message) {
            super(message);
        }

    }

    /**
     * The clone of an object is needed at once, and it cannot be created now, see
     * {@link #postpone(CloneSlot, CloneSlot)}. It has the message of a refused cycle for a copier of the user which
     * catches it, no stack trace: it is thrown for every value on the way.
     */
    static final class PostponedException extends ClonerException {

        private static final long serialVersionUID = 1L;

        /**
         * Slot of the object which is needed.
         */
        final transient CloneSlot slot;

        PostponedException(CloneSlot slot) {
            super((String) null);
            this.slot = slot;
        }

        @Override
        public String getMessage() {
            return cycle(slot.original).getMessage();
        }

        @Override
        @SuppressWarnings("UnsynchronizedOverridesSynchronized")
        public Throwable fillInStackTrace() {
            return this;
        }

    }

    private static ClonerException cycle(Object original) {
        return new ClonerException(String.format("Cannot clone %s: it is part of a reference cycle with an object "
            + "which needs it ready before its own clone exists. Copiers creating the clone from copied values "
            + "(records, Copyable, custom single-phase copiers) do not support such cycles.", describe(original)));
    }

    static String describe(Object original) {
        return String.format("%s@%x", original.getClass().getName(), System.identityHashCode(original));
    }

    @Override
    public synchronized void afterCopy(Callable<?> task) {
        if (afterCopy == null) {
            afterCopy = new ArrayList<>();
        }
        afterCopy.add(task);
    }

    /**
     * Invokes the tasks registered with {@link #afterCopy(Callable)}. Must be called after {@link #complete()}. The
     * tasks may copy objects and register other tasks: the copies are completed and the tasks are invoked until no
     * task remains.
     *
     * @throws Throwable if something went wrong
     */
    public void runAfterCopy() throws Throwable {
        for (List<Callable<?>> tasks = takeAfterCopy(); tasks != null; tasks = takeAfterCopy()) {
            for (Callable<?> task : tasks) {
                task.call();
            }
            complete();
            checkCopied();
        }
    }

    private synchronized List<Callable<?>> takeAfterCopy() {
        List<Callable<?>> tasks = afterCopy;
        afterCopy = null;
        return tasks;
    }

    /**
     * Completes all the delayed tasks.
     *
     * @throws Throwable if something went wrong
     */
    public abstract void complete() throws Throwable;

    /**
     * Copies the object given to {@code clone()}.
     *
     * @return clone, {@code null} also if the object is postponed: it is created with the rest of the graph
     */
    @HotPath("every call of the cloner")
    private <T> T copyRoot(T object) throws Exception {
        try {
            return copy(object);
        }
        catch (PostponedException e) {
            return null;
        }
    }

    /**
     * Returns the clone of the object given to {@code clone()}, which was postponed, or {@code null} if it is copied
     * to {@code null}. A copier of the user may have caught its failure.
     */
    @SuppressWarnings("unchecked")
    private <T> T clonePostponed(T object) {
        CloneSlot slot = slotOf(object);
        if (slot != null && !slot.isCreated()) {
            throw failed(object);
        }
        return slot != null ? (T) slot.getClone() : null;
    }

    /**
     * Copies the object with all the objects it references and invokes the tasks registered with
     * {@link #afterCopy(Callable)}: the work of {@code clone()}.
     *
     * @param <T> object type
     * @param object root of the graph
     * @return clone
     * @throws Throwable if something went wrong
     */
    @HotPath("every call of the cloner")
    // the exception only tells which object is needed, it has no stack trace
    @SuppressWarnings("PMD.PreserveStackTrace")
    <T> T copyGraph(T object) throws Throwable {
        try {
            root = object;
            T clone = copyRoot(object);
            root = null;
            complete();
            checkCopied();
            if (clone == null && object != null) {
                clone = clonePostponed(object);
            }
            runAfterCopy();
            return clone;
        }
        catch (DependencyFailedException e) {
            // a copier has caught the failure of the object which is needed here
            CopyFailure first = incomplete;
            throw first != null ? first.toThrow() : e;
        }
        catch (PostponedException e) {
            throw cycle(e.slot.original);
        }
        catch (Throwable e) {
            throw toThrow(e);
        }
    }

}
