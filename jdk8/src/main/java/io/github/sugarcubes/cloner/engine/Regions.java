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
import java.util.IdentityHashMap;
import java.util.List;

import io.github.sugarcubes.cloner.util.Checks;

/**
 * Completes what the values reference before the objects created from them are created, in a context of a single
 * thread, see {@link AbstractCopyContext#completeDeeply(CloneSlot)}: walks the originals reachable from the value,
 * depth first and without recursion, and completes the incomplete ones. An object being created or completed up the
 * stack of the thread is not completed: the value is in a reference cycle with it.
 *
 * <p>The walks of a copy are one search. A walk completes objects whose second phases create other objects from
 * values, which need walks of their own, nested. All of them share the objects visited and what is still to visit, so
 * every reference is followed once, whatever the number of the values and their nesting:</p>
 *
 * <ul>
 *     <li>The path of the search is a stack of components. The objects of a component reference each other, directly
 *     or through others (Gabow's algorithm for strongly connected components); each component references the next
 *     one. A reference back to a component of the path joins it with all the components above.</li>
 *     <li>A nested walk which meets a component of the path of an outer walk goes on with what is left to visit
 *     there: it is reachable from its value.</li>
 *     <li>A component from which everything is visited and which waits for nothing is deeply complete. One which waits
 *     for an object up the stack joins the component below in the same walk: the object up the stack references
 *     whatever is walked while it is there. At the end of the walk it is set aside as one object, a later walk which
 *     meets it goes on with what the objects it waited for reference.</li>
 *     <li>An object given to the driver, see {@link ValuesDriver}, is created when the walk comes to it, as if it were
 *     created nested: the walk is suspended and goes on after the driver has created the object, whose own walks run
 *     meanwhile above it.</li>
 * </ul>
 *
 * @author Maxim Butov
 */
final class Regions {

    private static final int OFF_PATH = -1;

    private final AbstractCopyContext context;

    private final References references;

    /**
     * The objects visited which are not known deeply complete.
     */
    private final IdentityHashMap<CloneSlot, Region> known = new IdentityHashMap<>();

    /**
     * Objects, and regions set aside before, of the components of {@link #path}, one component after another.
     */
    private final ArrayList<Region> visited = new ArrayList<>();

    /**
     * Objects referenced by those of the components of {@link #path} and not looked at yet, one component after
     * another.
     */
    private final ArrayList<CloneSlot> pending = new ArrayList<>();

    private final ArrayList<Component> path = new ArrayList<>();

    /**
     * Walks suspended until the driver creates an object, the last one first to go on.
     */
    private final ArrayList<Walk> suspended = new ArrayList<>();

    /**
     * Number of the failures: a failure of a copier forgets everything, and an outer walk which goes on after it, if a
     * copier of the user has caught it, starts again.
     */
    private int failures;

    /**
     * An object visited, or several set aside together.
     */
    private static final class Region {

        /**
         * Slot of the object, {@code null} for several.
         */
        final CloneSlot slot;

        /**
         * The regions set aside together, {@code null} for an object.
         */
        final Region[] parts;

        /**
         * The region which this one is a part of.
         */
        Region whole;

        /**
         * Index in {@link Regions#visited}.
         */
        int index = OFF_PATH;

        /**
         * The references of the object are in {@link Regions#pending}, or have been there.
         */
        boolean expanded;

        /**
         * See {@link Component#waits}, of a region set aside.
         */
        int waits;

        /**
         * Objects which a region set aside waited for and which are done: their references are to be visited.
         */
        List<CloneSlot> done;

        Region(CloneSlot slot, Region[] parts) {
            this.slot = slot;
            this.parts = parts;
        }

        /**
         * Returns the largest region which this one is a part of.
         */
        Region root() {
            Region root = this;
            while (root.whole != null) {
                root = root.whole;
            }
            for (Region region = this; region.whole != null; ) {
                Region next = region.whole;
                region.whole = root;
                region = next;
            }
            return root;
        }

    }

    /**
     * A component of the path.
     */
    private static final class Component {

        /**
         * Index of the first region of the component in {@link Regions#visited}.
         */
        final int first;

        /**
         * Index of the first object of the component in {@link Regions#pending}.
         */
        int firstPending;

        /**
         * Number of the objects of the component which the thread is creating or completing up its stack, or in the
         * frames of the driver.
         */
        int waits;

        Component(int first, int firstPending) {
            this.first = first;
            this.firstPending = firstPending;
        }

    }

    /**
     * A walk from a value.
     */
    private static final class Walk {

        final CloneSlot start;

        /**
         * Number of the components of the path when the walk started.
         */
        final int base;

        /**
         * Index of the component of the start; it goes down when a component of an outer walk is joined.
         */
        int floor;

        /**
         * The object which the driver creates while the walk is suspended, on top of the path.
         */
        Region created;

        Walk(CloneSlot start, int base) {
            this.start = start;
            this.base = base;
            this.floor = base;
        }

    }

    /**
     * Creates the search of a copy.
     *
     * @param context context of the copy
     * @param references references of the originals
     */
    Regions(AbstractCopyContext context, References references) {
        this.context = context;
        this.references = references;
    }

    /**
     * Completes the objects reachable from the object, except what waits for an object up the stack, and marks deeply
     * complete those which reference nothing incomplete. If the walk comes to an object which the driver has to create
     * first, and the driver has asked for the walk, it returns before the end: the driver creates the object and calls
     * it again.
     *
     * @param start slot of a completed object
     * @throws Exception if copying fails
     */
    void complete(CloneSlot start) throws Exception {
        ValuesDriver driver = context.getDriver();
        boolean suspendable = driver != null && driver.mayGoOnLater(start);
        try {
            while (!start.isDeeplyCompleted() && !walk(start, suspendable)) {
                // a failure was caught on the way
            }
        }
        catch (Throwable e) {
            forget();
            throw e;
        }
    }

    /**
     * After a failure nothing visited is known any more.
     */
    void forget() {
        failures++;
        known.keySet().forEach(CloneSlot::notWaitedByWalk);
        known.clear();
        visited.clear();
        pending.clear();
        path.clear();
        suspended.clear();
    }

    /**
     * Walks what is reachable from the object, or goes on with it.
     *
     * @return {@code false} if everything visited was forgotten meanwhile, see {@link #failures}
     */
    private boolean walk(CloneSlot start, boolean suspendable) throws Exception {
        int before = failures;
        Walk goesOn = suspendable ? takeSuspended(start) : null;
        Walk walk = goesOn != null ? goesOn : new Walk(start, path.size());
        // an object which the driver has to create first
        Region given = goesOn != null ? expand(walk.created) : enter(start);
        while (failures == before) {
            if (given != null) {
                if (suspendable) {
                    walk.created = given;
                    suspended.add(walk);
                    context.getDriver().createFirst(given.slot);
                    return true;
                }
                given = createNow(given);
                continue;
            }
            walk.floor = Math.min(walk.floor, path.size() - 1);
            if (isOver(walk)) {
                finish(walk);
                return true;
            }
            given = next();
        }
        return false;
    }

    /**
     * Creates the object given to the driver, nested, and takes its references.
     */
    private Region createNow(Region given) throws Exception {
        int before = failures;
        try {
            context.getDriver().createNow(given.slot);
        }
        catch (AbstractCopyContext.PostponedException e) {
            // it waits for an object up the stack, and the walk for it
        }
        return failures == before ? expand(given) : null;
    }

    /**
     * Returns the walk suspended last if it is the walk from the object and may go on. Until the object which it waits
     * for is created, a walk from the same object is another one: of a component of that object.
     */
    private Walk takeSuspended(CloneSlot start) {
        int last = suspended.size() - 1;
        if (last < 0) {
            return null;
        }
        Walk walk = suspended.get(last);
        return walk.start == start && !walk.created.slot.isBusyByCurrentThread() ? suspended.remove(last) : null;
    }

    /**
     * Tells whether everything reachable from the start of the walk is visited.
     */
    private boolean isOver(Walk walk) {
        return path.size() - 1 == walk.floor && pending.size() == top().firstPending;
    }

    /**
     * Visits the next object, or leaves the component on top if nothing is left there.
     *
     * @return the object if the driver has to create it first, otherwise {@code null}
     */
    private Region next() throws Exception {
        if (pending.size() > top().firstPending) {
            return enter(pending.remove(pending.size() - 1));
        }
        if (top().waits == 0) {
            deeplyCompleted();
        }
        else {
            join();
        }
        return null;
    }

    private Component top() {
        return path.get(path.size() - 1);
    }

    /**
     * Visits the object: makes its component the top of the path, completes the object and takes its references.
     *
     * @return the object if the driver has to create it first, otherwise {@code null}
     */
    private Region enter(CloneSlot slot) throws Exception {
        if (slot.isDeeplyCompleted()) {
            return null;
        }
        Region region = known.get(slot);
        if (region != null) {
            return enterAgain(region);
        }
        region = new Region(slot, null);
        known.put(slot, region);
        push(region);
        if (!slot.isBusyByCurrentThread()) {
            int before = failures;
            // nested walks may join the component with those below, and leave it on top
            context.completeSlotOfWalk(slot);
            if (failures != before) {
                return null;
            }
        }
        return expand(region);
    }

    /**
     * An object visited before is met again.
     */
    private Region enterAgain(Region region) throws Exception {
        Region root = region.root();
        if (root.index == OFF_PATH) {
            push(root);
        }
        else {
            while (top().first > root.index) {
                join();
            }
        }
        CloneSlot slot = region.slot;
        if (!region.expanded && !slot.isWaitedByWalk() && !slot.isCreated() && !slot.isBusyByCurrentThread()) {
            // postponed when it was visited, may be created now
            int before = failures;
            context.completeSlotOfWalk(slot);
            if (failures != before) {
                return null;
            }
        }
        // maybe done since it was visited, or being created now and waited for again
        return expand(region);
    }

    /**
     * Puts the region on the path as a component.
     */
    private void push(Region region) {
        Component component = new Component(visited.size(), pending.size());
        region.index = visited.size();
        visited.add(region);
        component.waits = region.waits;
        region.waits = 0;
        path.add(component);
        if (region.done != null) {
            pending.addAll(region.done);
            region.done = null;
        }
    }

    /**
     * Joins the component on top with the one below.
     */
    private void join() {
        Component joined = path.remove(path.size() - 1);
        top().waits += joined.waits;
    }

    /**
     * Takes the references of the object of the component on top, or waits for the object if it is being created or
     * completed.
     *
     * @return the object if the driver has to create it first, otherwise {@code null}
     */
    private Region expand(Region region) throws Exception {
        CloneSlot slot = region.slot;
        if (region.expanded || slot.isWaitedByWalk()) {
            return null;
        }
        if (AbstractCopyContext.isNeverCreated(slot)) {
            // nothing to complete
            region.expanded = true;
            return null;
        }
        if (!slot.isCreated() || slot.isBusyByCurrentThread()) {
            return waitFor(region);
        }
        region.expanded = true;
        if (!slot.isCompleted()) {
            visitBlockers(slot);
        }
        references.forEach(slot, context.copierOfStarted(slot.original), this::reference);
        return null;
    }

    /**
     * The object of the component on top is being created or completed, or cannot be created yet.
     *
     * @return the object if the driver has to create it first, otherwise {@code null}
     */
    private Region waitFor(Region region) {
        CloneSlot slot = region.slot;
        ValuesDriver driver = context.getDriver();
        if (driver != null && driver.isGiven(slot)) {
            return region;
        }
        top().waits++;
        slot.waitedByWalk();
        if (!slot.isBusyByCurrentThread()) {
            // postponed: the walk comes to what it needs, which may be possible to create, now or later
            visitBlockers(slot);
        }
        return null;
    }

    /**
     * The objects which the object of the component on top waits for are to be visited.
     */
    private void visitBlockers(CloneSlot slot) {
        CloneSlot[] blockers = slot.getBlockers();
        for (CloneSlot blocker : blockers) {
            pending.add(blocker);
        }
        if (blockers.length == 0) {
            // must not happen; never deeply complete
            top().waits++;
        }
    }

    private void reference(Object original) {
        CloneSlot slot = original != null ? context.slotOf(original) : null;
        if (slot != null && !slot.isDeeplyCompleted()) {
            pending.add(slot);
        }
    }

    /**
     * An object which a walk waits for, see {@link CloneSlot#waitedByWalk()}, is created or completed, or may be
     * created now: its references are to be visited.
     *
     * @param slot slot of the object
     */
    void done(CloneSlot slot) {
        slot.notWaitedByWalk();
        Region region = known.get(slot);
        if (region == null) {
            return;
        }
        Region root = region.root();
        if (root.index == OFF_PATH) {
            root.waits--;
            if (root.done == null) {
                root.done = new ArrayList<>(1);
            }
            root.done.add(slot);
            return;
        }
        int k = path.size() - 1;
        while (path.get(k).first > root.index) {
            // usually on top: rare
            path.get(k--).firstPending++;
        }
        path.get(k).waits--;
        pending.add(k == path.size() - 1 ? pending.size() : path.get(k + 1).firstPending - 1, slot);
    }

    /**
     * The walk is over: its component is deeply complete, or is set aside; a component of an outer walk is left to it.
     */
    private void finish(Walk walk) {
        if (walk.floor < walk.base) {
            return;
        }
        Component component = top();
        if (component.waits == 0) {
            deeplyCompleted();
            return;
        }
        List<Region> parts = visited.subList(component.first, visited.size());
        Region region;
        if (parts.size() == 1) {
            region = parts.get(0);
        }
        else {
            region = new Region(null, parts.toArray(new Region[0]));
            for (Region part : region.parts) {
                part.index = OFF_PATH;
                part.whole = region;
            }
        }
        region.index = OFF_PATH;
        region.waits = component.waits;
        parts.clear();
        path.remove(path.size() - 1);
    }

    /**
     * Marks the objects of the component on top deeply complete, forgets them.
     */
    private void deeplyCompleted() {
        Component component = path.remove(path.size() - 1);
        // grows by the parts of the regions set aside
        for (int k = component.first; k < visited.size(); k++) {
            Region region = visited.get(k);
            if (region.slot != null) {
                known.remove(region.slot);
                if (region.slot.isCompleted()) {
                    region.slot.deeplyCompleted();
                }
                else if (!AbstractCopyContext.isNeverCreated(region.slot)) {
                    throw Checks.mustNotHappen();
                }
            }
            else {
                for (Region part : region.parts) {
                    visited.add(part);
                }
            }
        }
        visited.subList(component.first, visited.size()).clear();
    }

}
