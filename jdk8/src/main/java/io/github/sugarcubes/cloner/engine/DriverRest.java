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

import io.github.sugarcubes.cloner.engine.ValuesDriver.Frame;

/**
 * What a {@link ValuesDriver} leaves until the object for which it was started is created: the postponed objects which
 * nothing has needed, and the objects given to it which its frames have not created.
 *
 * @author Maxim Butov
 */
final class DriverRest {

    private final AbstractCopyContext context;

    private final GivenFrames given;

    /**
     * Slots of the postponed objects, see {@link #add(CloneSlot)}.
     */
    private final ArrayDeque<CloneSlot> postponed = new ArrayDeque<>();

    /**
     * Creates the rest of a driver.
     *
     * @param context context of the copy
     * @param given objects given to the driver
     */
    DriverRest(AbstractCopyContext context, GivenFrames given) {
        this.context = context;
        this.given = given;
    }

    /**
     * Takes a postponed object which may be created now, see
     * {@link AbstractCopyContext#scheduleCreation(CloneSlot)}: the frames which need it create it, or the driver after
     * them.
     *
     * @param slot slot of the object, which nobody has started
     */
    void add(CloneSlot slot) {
        postponed.add(slot);
    }

    /**
     * The object given to the driver, not started, is created later as a postponed one, not by its frame.
     *
     * @param frame frame of the object
     * @throws Exception if copying fails
     */
    void giveBack(Frame frame) throws Exception {
        // it may be among the frames already
        frame.done = true;
        given.take(frame.original);
        frame.slot.postpone(null);
        context.createLater(frame.slot);
    }

    /**
     * Creates the objects, one after another.
     *
     * @throws Exception if copying fails
     */
    void create() throws Exception {
        while (true) {
            for (Frame frame : new ArrayList<>(given.notActive())) {
                giveBack(frame);
            }
            CloneSlot slot = postponed.poll();
            if (slot == null) {
                return;
            }
            context.createPostponed(slot);
        }
    }

    /**
     * After a failure the driver ends before it has created everything: a copier of the user may catch the failure, then
     * the copy goes on, and the objects left are created at its end.
     *
     * @throws Exception if copying fails
     */
    void leave() throws Exception {
        for (Frame frame : given.notActive()) {
            frame.slot.postpone(null);
            context.scheduleLast(frame.slot);
        }
        for (CloneSlot slot : postponed) {
            context.scheduleLast(slot);
        }
    }

}
