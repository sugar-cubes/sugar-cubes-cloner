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

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.function.Supplier;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.UncopyableObjectException;
import io.github.sugarcubes.cloner.spi.ValuesModel;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.HotPath;
import io.github.sugarcubes.cloner.util.PrimitiveType;

/**
 * Copier of objects created from the values of their components, e.g. records. Gets from the low-level
 * {@link ValuesModel} how to read the values and to create an instance, and decides itself what to copy: copies the
 * values completely before creating the clone, so the constructor may validate or copy them.
 *
 * <p>An object may be part of a reference cycle, e.g. a record may contain itself in a list component. Then the list
 * cannot be completed before the clone exists, and the constructor gets it incomplete. This works if the constructor
 * keeps the component as is: the list is completed after the clone is registered. If the constructor replaces or
 * reads it (defensive copy, validation), the object cannot be cloned and {@link ClonerException} is thrown.</p>
 *
 * <p>Objects created from values nested in each other are created by recursion up to a depth of the thread, see
 * {@link AbstractCopyContext#MAX_CREATION_DEPTH}; beyond it the copier creates the rest of the nested ones itself,
 * from frames in the heap, so a chain of any length fits the stack.</p>
 *
 * @param <T> type
 * @author Maxim Butov
 */
public class ValuesCopier<T> implements ObjectCopier<T> {

    private final ValuesModel<T> model;

    private final CopyPolicy<Field> policy;

    private final FieldValues values;

    private final boolean shallow;

    /**
     * Rules of the components, created on the first copy: the model does not tell the number of the components. The
     * number may differ from instance to instance (elements of an immutable collection), then the rules grow to the
     * largest instance; a rule depends only on the index.
     */
    private volatile Rule[] rules;

    /**
     * What the clone gets in a component.
     */
    private static final class Rule {

        static final Rule COPY = new Rule(null, null);

        static final Rule ORIGINAL = new Rule(null, null);

        /**
         * Field of the component and the supplier of its value, or {@code null} for {@link #COPY} and
         * {@link #ORIGINAL}.
         */
        final Field field;

        final Supplier<?> value;

        Rule(Field field, Supplier<?> value) {
            this.field = field;
            this.value = value;
        }

    }

    /**
     * Creates the copier.
     *
     * @param model low-level model of the type
     * @param shallow shallow mode: values are passed to the constructor as is
     */
    public ValuesCopier(ValuesModel<T> model, boolean shallow) {
        this(model, CopyPolicy.defaultPolicy(), FieldValues.NONE, shallow);
    }

    /**
     * Creates the copier which applies the field actions and values to the components which have fields, see
     * {@link ValuesModel#fieldOf(int)}.
     *
     * @param model low-level model of the type
     * @param policy field copy policy
     * @param values values of fields, which have priority over the policy
     * @param shallow shallow mode: values are passed to the constructor as is
     */
    public ValuesCopier(ValuesModel<T> model, CopyPolicy<Field> policy, FieldValues values, boolean shallow) {
        this.model = model;
        this.policy = policy;
        this.values = values;
        this.shallow = shallow;
    }

    private Rule[] rules(int count) {
        Rule[] known = rules;
        if (known == null || known.length < count) {
            known = new Rule[count];
            for (int k = 0; k < count; k++) {
                known[k] = rule(model.fieldOf(k));
            }
            rules = known;
        }
        return known;
    }

    private Rule rule(Field field) {
        Rule byDefault = shallow ? Rule.ORIGINAL : Rule.COPY;
        if (field == null) {
            return byDefault;
        }
        Supplier<?> value = values.valueOf(field);
        if (value != null) {
            return new Rule(field, value);
        }
        switch (policy.getAction(field)) {
            case DEFAULT:
                return byDefault;
            case ORIGINAL:
                return Rule.ORIGINAL;
            case CLEAR:
                Object zero = PrimitiveType.defaultValue(field.getType());
                return new Rule(field, () -> zero);
            default:
                throw Checks.mustNotHappen();
        }
    }

    @HotPath
    @Override
    public T copy(T original, CopyContext context) throws Exception {
        if (!(context instanceof RegistrationContext)) {
            return context.register(copyNested(original, context));
        }
        RegistrationContext registration = (RegistrationContext) context;
        int[] depth = registration.creationDepth();
        if (depth[0] >= AbstractCopyContext.MAX_CREATION_DEPTH) {
            return context.register(new Driver(registration.context()).create(this, original));
        }
        depth[0]++;
        try {
            return context.register(copyNested(original, context));
        }
        finally {
            depth[0]--;
        }
    }

    /**
     * Creates the clone, the components by recursion.
     */
    @HotPath
    private T copyNested(T original, CopyContext context) throws Exception {
        Object[] originals = model.read(original);
        Rule[] rules = rules(originals.length);
        Object[] copies = new Object[originals.length];
        for (int k = 0; k < originals.length; k++) {
            copies[k] = copyOf(rules[k], originals[k], context);
        }
        return create(original, originals, rules, copies, context);
    }

    /**
     * Returns what the clone gets in a component.
     */
    @HotPath
    private static Object copyOf(Rule rule, Object value, CopyContext context) throws Exception {
        if (rule == Rule.ORIGINAL) {
            return value;
        }
        return rule == Rule.COPY ? context.copyComplete(value) : FieldValues.check(rule.field, rule.value.get());
    }

    /**
     * Creates the clone from the values of its components.
     */
    @HotPath
    private T create(T original, Object[] originals, Rule[] rules, Object[] copies, CopyContext context) {
        // checked after all copies: copying of a later component may complete an earlier one
        boolean[] incomplete = null;
        for (int k = 0; k < originals.length; k++) {
            if (rules[k] == Rule.COPY && !context.isComplete(originals[k])) {
                if (incomplete == null) {
                    incomplete = new boolean[originals.length];
                }
                incomplete[k] = true;
            }
        }
        return incomplete == null ? model.createLike(original, copies)
            : createWithIncomplete(original, copies, incomplete);
    }

    /**
     * Creates the clone from values some of which are not complete yet because of a reference cycle, and checks that
     * the constructor keeps them as is.
     */
    // the failure of the constructor is the cause, ClonerException only wraps it
    @SuppressWarnings("PMD.PreserveStackTrace")
    private T createWithIncomplete(T original, Object[] copies, boolean[] incomplete) {
        T clone;
        try {
            clone = model.createLike(original, copies);
        }
        catch (ClonerException e) {
            throw cycleError(original, "its constructor fails", e.getCause());
        }
        Object[] kept = model.read(clone);
        for (int k = 0; k < copies.length; k++) {
            if (incomplete[k] && kept[k] != copies[k]) {
                throw cycleError(original, String.format("its constructor replaces the component '%s'", model.nameOf(k)),
                    null);
            }
        }
        return clone;
    }

    private static ClonerException cycleError(Object original, String reason, Throwable cause) {
        return new ClonerException(String.format("Cannot clone %s: it is part of a reference cycle, so some of its "
            + "components are not completely copied when the clone is created, and %s.",
            original.getClass().getName(), reason), cause);
    }


    /**
     * Creates nested objects created from values without recursion: a frame in the heap for every object whose
     * components are being copied. A component which is an object created from values not started yet gets a frame of
     * its own, its slot started by the current thread; the other components are copied by
     * {@link CopyContext#copyComplete(Object)}, as by the recursion.
     */
    private static final class Driver {

        private final AbstractCopyContext context;

        private final ArrayDeque<Frame> frames = new ArrayDeque<>();

        Driver(AbstractCopyContext context) {
            this.context = context;
        }

        /**
         * An object whose components are being copied.
         */
        private static final class Frame {

            final ValuesCopier<Object> copier;

            final Object original;

            /**
             * Slot of the object, {@code null} for the object the driver was started for: its creation is registered
             * by the context which called the copier.
             */
            final CloneSlot slot;

            final Object[] originals;

            final Rule[] rules;

            final Object[] copies;

            int index;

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
         */
        @SuppressWarnings("unchecked")
        <T> T create(ValuesCopier<T> copier, T original) throws Exception {
            frames.push(new Frame((ValuesCopier<Object>) copier, original, null));
            try {
                while (true) {
                    Frame frame = frames.peek();
                    if (frame.index < frame.originals.length) {
                        next(frame);
                        continue;
                    }
                    Object clone = frame.copier.create(frame.original, frame.originals, frame.rules, frame.copies,
                        context);
                    frames.pop();
                    if (frame.slot == null) {
                        return (T) clone;
                    }
                    context.createdFromValues(frame.slot, clone);
                    Frame outer = frames.peek();
                    outer.copies[outer.index++] = clone;
                }
            }
            catch (Throwable e) {
                failed(e);
                throw e;
            }
        }

        /**
         * Copies the next component of the frame, or starts the frame of the component.
         */
        @SuppressWarnings("unchecked")
        private void next(Frame frame) throws Exception {
            int k = frame.index;
            Rule rule = frame.rules[k];
            Object value = frame.originals[k];
            if (rule == Rule.COPY) {
                CloneSlot slot = context.startFromValues(value);
                if (slot != null) {
                    frames.push(new Frame((ValuesCopier<Object>) context.copierOf(value), value, slot));
                    return;
                }
            }
            frame.copies[k] = copyOf(rule, value, context);
            frame.index++;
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
        }

    }

}
