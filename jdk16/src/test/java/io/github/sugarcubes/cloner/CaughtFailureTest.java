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

import java.io.IOException;
import java.util.List;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import io.github.sugarcubes.cloner.generation.CopyConstructors;

/**
 * A copier of the user which catches a failure of the context: {@code clone()} returns no graph with an object whose
 * copying has failed in the middle.
 */
class CaughtFailureTest {

    private static final String NOT_COPIED = "not copied";

    /**
     * The copier of the user treats the first value as optional.
     */
    static final class Holder {

        Object optional;

        Object other;

        Holder(Object optional, Object other) {
            this.optional = optional;
            this.other = other;
        }

    }

    /**
     * Copied by its fields, fails in the middle.
     */
    static final class Part {

        String first = "first";

        Object middle;

        List<String> last = List.of("last");

        Part(Object middle) {
            this.middle = middle;
        }

    }

    static final class Ref {

        final Object value;

        Ref(Object value) {
            this.value = value;
        }

    }

    record Pair(Object left, Object right) {
    }

    static final class Built {

        Object value;

        Built(Object value) {
            this.value = value;
        }

        protected Built(CopyConstructors marker, Built original, CopyContext context) throws Exception {
            CopyConstructors.register(context, this);
            this.value = CopyConstructors.copy(context, original.value, this, Built.class, "value");
        }

    }

    private static ObjectCopier<Holder> catching(boolean optionalFirst) {
        return (original, context) -> {
            Holder clone = context.register(new Holder(null, null));
            if (!optionalFirst) {
                clone.other = context.copy(original.other);
            }
            try {
                clone.optional = context.copyComplete(original.optional);
            }
            catch (Exception e) {
                clone.optional = NOT_COPIED;
            }
            if (optionalFirst) {
                clone.other = context.copy(original.other);
            }
            return clone;
        };
    }

    /**
     * The same without the catch.
     */
    private static final ObjectCopier<Holder> THROWING = (original, context) -> {
        Holder clone = context.register(new Holder(null, null));
        clone.optional = context.copyComplete(original.optional);
        clone.other = context.copy(original.other);
        return clone;
    };

    private static ReflectionClonerBuilder builder(CloningMode mode) {
        return Cloners.builder().mode(mode);
    }

    /**
     * Cloning of the graph fails as it does if the copier of the holder does not catch the failure.
     */
    private static void assertFails(CloningMode mode, UnaryOperator<ReflectionClonerBuilder> settings, Object optional,
        Object other) {
        for (boolean generated : new boolean[] {true, false}) {
            ClonerException expected = failure(settings.apply(builder(mode).generatedCopiers(generated))
                .copier(Holder.class, THROWING).build(), new Holder(optional, other));
            for (boolean optionalFirst : new boolean[] {true, false}) {
                Cloner cloner = settings.apply(builder(mode).generatedCopiers(generated))
                    .copier(Holder.class, catching(optionalFirst)).build();

                ClonerException e = failure(cloner, new Holder(optional, other));

                Assertions.assertSame(expected.getClass(), e.getClass());
                Assertions.assertEquals(message(expected), message(e));
                // the cloner is usable
                Assertions.assertEquals("a", ((Holder) cloner.clone(new Holder("a", null))).optional);
            }
        }
    }

    /**
     * The message without the objects through which the exception has passed: another reference may be followed first,
     * and the object whose copier has caught it is not one of them.
     */
    private static String message(ClonerException e) {
        return e.getMessage().replaceAll("( in [\\w.$]+)+:", ":");
    }

    private static ClonerException failure(Cloner cloner, Object object) {
        return Assertions.assertThrows(ClonerException.class, () -> cloner.clone(object));
    }

    private static Cloner cloner(CloningMode mode, UnaryOperator<ReflectionClonerBuilder> settings) {
        return settings.apply(builder(mode)).copier(Holder.class, catching(true)).build();
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectCopiedByFields(CloningMode mode) {
        Part part = new Part(new Thread());

        assertFails(mode, UnaryOperator.identity(), part, new Ref(part));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectReferencedByTheOptionalOne(CloningMode mode) {
        Part part = new Part(new Thread());

        assertFails(mode, UnaryOperator.identity(), new Ref(List.of(part)), new Ref(part));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectOfSinglePhaseCopier(CloningMode mode) {
        Part part = new Part(null);
        ObjectCopier<Part> copier = (original, context) -> {
            context.register(new Part(null));
            throw new IOException("single");
        };

        assertFails(mode, builder -> builder.copier(Part.class, copier), part, new Ref(part));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectOfTwoPhaseCopier(CloningMode mode) {
        Part part = new Part(null);

        assertFails(mode, builder -> builder.copier(Part.class, new TwoPhaseObjectCopier<Part>() {

            @Override
            public Part allocate(Part original) {
                return new Part(null);
            }

            @Override
            public void deepCopy(Part original, Part clone, CopyContext context) throws Exception {
                throw new IOException("two");
            }

        }), part, new Ref(part));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectOfCopyConstructor(CloningMode mode) {
        Built built = new Built(new Thread());

        assertFails(mode, UnaryOperator.identity(), built, new Ref(built));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectFilledByTask(CloningMode mode) {
        Part part = new Part(null);
        ObjectCopier<Part> copier = (original, context) -> {
            Part clone = context.register(new Part(null));
            context.thenInvoke(() -> {
                throw new ClonerException("task");
            });
            return clone;
        };

        assertFails(mode, builder -> builder.copier(Part.class, copier), part, new Ref(part));
    }

    /**
     * The clone of the record does not exist, but an object which waits for it does.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectWaitingForRecord(CloningMode mode) {
        Part part = new Part(null);
        Pair pair = new Pair(part, new Thread());
        part.middle = pair;

        assertFails(mode, UnaryOperator.identity(), pair, new Ref(part));
    }

    /**
     * What needs the object whose failure is caught fails with that failure, not because of it.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void recordOfTheFailedObject(CloningMode mode) {
        Part part = new Part(new Thread());

        assertFails(mode, UnaryOperator.identity(), part, new Pair(part, "right"));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void caughtInTaskAfterTheCopy(CloningMode mode) {
        Part part = new Part(new Thread());
        Cloner cloner = builder(mode).copier(Holder.class, (Holder original, CopyContext context) -> {
            Holder clone = context.register(new Holder(null, null));
            context.afterCopy(() -> {
                try {
                    clone.optional = context.copyComplete(original.optional);
                }
                catch (ClonerException e) {
                    clone.other = context.copy(original.other);
                }
                return null;
            });
            return clone;
        }).build();

        Assertions.assertInstanceOf(UncopyableObjectException.class, failure(cloner, new Holder(part, new Ref(part))));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void nothingIsRegistered(CloningMode mode) {
        ObjectCopier<Part> failing = (original, context) -> {
            throw new IOException("before the registration");
        };

        Holder live = cloner(mode, UnaryOperator.identity()).clone(new Holder(new Thread(), "other"));
        Holder failed = cloner(mode, builder -> builder.copier(Part.class, failing))
            .clone(new Holder(new Part(null), "other"));

        Assertions.assertEquals(NOT_COPIED, live.optional);
        Assertions.assertEquals("other", live.other);
        Assertions.assertEquals(NOT_COPIED, failed.optional);
        Assertions.assertEquals("other", failed.other);
    }

    /**
     * The record is not created, its component is, and the clone references it: it is complete.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void componentOfRecordWhichIsNotCreated(CloningMode mode) {
        for (int k = 0; k < 200; k++) {
            Part part = new Part(new Part("inner"));
            Pair pair = new Pair(new Ref(part), new Thread());

            Holder clone = cloner(mode, UnaryOperator.identity()).clone(new Holder(pair, List.of(part)));

            Assertions.assertEquals(NOT_COPIED, clone.optional);
            Part copy = (Part) ((List<?>) clone.other).get(0);
            Assertions.assertNotSame(part, copy);
            Assertions.assertEquals("first", copy.first);
            Assertions.assertEquals(List.of("last"), copy.last);
            Assertions.assertEquals("inner", ((Part) copy.middle).middle);
        }
    }

    /**
     * What the holder references is completed for the record above it: the object which was not created does not matter.
     * On both sides of the depth from which records are created without recursion.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void holderInRecords(CloningMode mode) {
        for (boolean optionalFirst : new boolean[] {true, false}) {
            Cloner cloner = builder(mode).copier(Holder.class, catching(optionalFirst)).build();
            for (int depth : new int[] {1, 10, 63, 64, 65, 66, 200}) {
                String name = "optional first " + optionalFirst + ", depth " + depth;
                Part part = new Part("inner");
                Holder holder = new Holder(new Pair("left", new Thread()), part);
                for (Object component : new Object[] {holder, new Ref(holder), List.of(part, holder),
                    new Object[] {holder, new Ref(holder)}}) {
                    Object nested = component;
                    for (int k = 0; k < depth; k++) {
                        nested = new Pair(nested, part);
                    }

                    Object[] clone = Assertions.assertDoesNotThrow(
                        () -> cloner.clone(new Object[] {holder, nestedOnce(component), part}), name);
                    assertCopiedWithoutOptional((Holder) clone[0], (Part) clone[2], name);

                    Object original = nested;
                    Object result = Assertions.assertDoesNotThrow(() -> cloner.clone(original), name);
                    Part copy = (Part) ((Pair) result).right;
                    for (int k = 0; k < depth; k++) {
                        Assertions.assertSame(copy, ((Pair) result).right, name);
                        result = ((Pair) result).left;
                    }
                    if (component == holder) {
                        assertCopiedWithoutOptional((Holder) result, copy, name);
                    }
                }
            }
        }
    }

    private static Pair nestedOnce(Object component) {
        return new Pair(component, "right");
    }

    private static void assertCopiedWithoutOptional(Holder clone, Part part, String name) {
        Assertions.assertEquals(NOT_COPIED, clone.optional, name);
        Assertions.assertSame(part, clone.other, name);
        Assertions.assertEquals("inner", part.middle, name);
        Assertions.assertEquals(List.of("last"), part.last, name);
    }

    /**
     * The copier which fails has asked for an object whose fields wait to be copied then.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectWaitingToBeFilled(CloningMode mode) {
        Part part = new Part("inner");
        ObjectCopier<Ref> failing = (original, context) -> {
            context.copy(original.value);
            throw new ClonerException("before the registration");
        };

        Holder clone = cloner(mode, builder -> builder.copier(Ref.class, failing))
            .clone(new Holder(new Ref(part), part));

        Assertions.assertEquals(NOT_COPIED, clone.optional);
        Part copy = (Part) clone.other;
        Assertions.assertEquals("inner", copy.middle);
        Assertions.assertEquals(List.of("last"), copy.last);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void failureOfAnotherCloner(CloningMode mode) {
        Cloner cloner = builder(mode).copier(Holder.class, (Holder original, CopyContext context) -> {
            Holder clone = context.register(new Holder(null, null));
            try {
                clone.optional = Cloners.clone(original.optional);
            }
            catch (ClonerException e) {
                clone.optional = NOT_COPIED;
            }
            return clone;
        }).build();

        Assertions.assertEquals(NOT_COPIED, cloner.clone(new Holder(new Part(new Thread()), null)).optional);
    }

    /**
     * An exception which the copier throws instead of the caught one is the one of {@code clone()}.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void copierThrowsAnotherException(CloningMode mode) {
        Cloner cloner = builder(mode).copier(Holder.class, (Holder original, CopyContext context) -> {
            context.register(new Holder(null, null));
            try {
                return new Holder(context.copyComplete(original.optional), null);
            }
            catch (ClonerException e) {
                throw new IllegalStateException("own", e);
            }
        }).build();

        ClonerException e = failure(cloner, new Holder(new Part(new Thread()), null));

        Assertions.assertInstanceOf(IllegalStateException.class, e.getCause());
    }

}
