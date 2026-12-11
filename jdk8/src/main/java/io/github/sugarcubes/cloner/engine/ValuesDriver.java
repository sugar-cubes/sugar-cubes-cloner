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
import java.util.IdentityHashMap;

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
     * Frames of the objects whose components are being copied, the innermost first.
     */
    private final ArrayDeque<Frame> frames = new ArrayDeque<>();

    /**
     * Frames of the objects given to the driver by second phases, not active yet, by their originals.
     */
    private final IdentityHashMap<Object, Frame> deferred = new IdentityHashMap<>();

    /**
     * Originals of {@link #deferred} in the order they came.
     */
    private final ArrayDeque<Object> deferredOrder = new ArrayDeque<>();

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
         * The object is a component of the frame below, which gets the clone; an object given by a second phase gets
         * it by the hole.
         */
        boolean component;

        /**
         * {@link AbstractCopyContext#notDeepCount()} when the frame was started: the object is deeply complete if its
         * components do not change it.
         */
        int notDeep = -1;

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
     * Creates the clone of the object and of the objects created from values nested in it.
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
        ValuesDriver outer = context.getDriver();
        ValuesDriver driver = new ValuesDriver(context);
        context.setDriver(driver);
        try {
            return (T) driver.run(new Frame((ValuesCopier<Object>) copier, original, null));
        }
        finally {
            context.setDriver(outer);
        }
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
                activateDeferred();
                Frame frame = frames.peek();
                if (frame.index < frame.originals.length) {
                    next(frame);
                    continue;
                }
                Object clone = frame.copier.create(frame.original, frame.originals, frame.rules, frame.copies, context);
                frames.pop();
                if (frame.slot == null) {
                    return clone;
                }
                context.createdFromValues(frame.slot, clone, frame.notDeep == context.notDeepCount());
                if (frame.component) {
                    Frame outer = frames.peek();
                    outer.copies[outer.index++] = clone;
                }
            }
        }
        catch (Throwable e) {
            failed(e);
            throw e;
        }
    }

    /**
     * The objects given by the second phases are created before the frame which was copying a component when they
     * came: the component waits for them.
     */
    private void activateDeferred() {
        for (Object original; (original = deferredOrder.poll()) != null; ) {
            Frame frame = deferred.remove(original);
            if (frame != null) {
                push(frame);
            }
        }
    }

    private void push(Frame frame) {
        frame.notDeep = context.notDeepCount();
        frames.push(frame);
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
            Frame component = componentFrame(value);
            if (component != null) {
                component.component = true;
                push(component);
                return;
            }
        }
        frame.copies[k] = ValuesCopier.copyOf(rule, value, context);
        frame.index++;
    }

    /**
     * Returns the frame of a component which is an object created from values not created yet: started now, or given
     * to the driver by a second phase before.
     */
    @SuppressWarnings("unchecked")
    private Frame componentFrame(Object value) {
        CloneSlot slot = context.startFromValues(value);
        if (slot != null) {
            return new Frame((ValuesCopier<Object>) context.copierOf(value), value, slot);
        }
        return value != null ? deferred.remove(value) : null;
    }

    /**
     * The objects of the frames are not created: the objects waiting for them fail. The holders of an uncopyable
     * object are the objects of the frames, the innermost first, as by the recursion.
     */
    private void failed(Throwable e) {
        for (Frame frame; (frame = frames.poll()) != null; ) {
            if (frame.slot != null) {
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
    }

}
