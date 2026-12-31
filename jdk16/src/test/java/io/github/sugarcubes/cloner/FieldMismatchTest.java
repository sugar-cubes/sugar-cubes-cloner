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
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import io.github.sugarcubes.cloner.generation.CopyConstructors;

/**
 * The message of a failure names the field which a clone does not fit, whatever copies the object, and the type of the
 * object which could not be copied, whatever thread copies it.
 */
class FieldMismatchTest {

    static final class Val {

        Object back;

    }

    static class Parent {

        Object first = new ArrayList<>(List.of("first"));

        Val value;

        Object last = "last";

    }

    static final class Child extends Parent {

        Object own = new ArrayList<>(List.of("own"));

    }

    static final class FinalField {

        final Object first = new ArrayList<>(List.of("first"));

        final Val value;

        FinalField(Val value) {
            this.value = value;
        }

    }

    record Component(int number, Object first, Val value) {
    }

    static final class Built {

        Object first = "first";

        Val value;

        Built(Val value) {
            this.value = value;
        }

        protected Built(CopyConstructors marker, Built original, CopyContext context) throws Exception {
            CopyConstructors.register(context, this);
            this.first = CopyConstructors.copy(context, original.first, this, Built.class, "first");
            this.value = (Val) CopyConstructors.copy(context, original.value, this, Built.class, "value");
        }

    }

    static final class Link {

        Object next;

    }

    static final class Fail {
    }

    private static final class WrongAllocation extends TwoPhaseObjectCopier<Object> {

        @Override
        public Object allocate(Object original) {
            return "wrong";
        }

        @Override
        public void deepCopy(Object original, Object clone, CopyContext context) {
        }

    }

    private static Parent parent(Parent parent, Val value) {
        parent.value = value;
        return parent;
    }

    private static ClonerException failure(Cloner cloner, Object original) {
        return Assertions.assertThrows(ClonerException.class, () -> cloner.clone(original));
    }

    private static void assertNamesField(CloningMode mode, Object original, Val value, Class<?> type) {
        List<UnaryOperator<ReflectionClonerBuilder>> mistakes = List.of(
            builder -> builder.clone(value, "wrong"),
            builder -> builder.copier(Val.class, (object, context) -> context.register("wrong")),
            builder -> builder.copier(Val.class, new WrongAllocation()));
        for (boolean generated : new boolean[] {true, false}) {
            for (UnaryOperator<ReflectionClonerBuilder> mistake : mistakes) {
                Cloner cloner = mistake.apply(Cloners.builder().mode(mode).generatedCopiers(generated)).build();
                for (Object graph : new Object[] {original, new ArrayList<>(List.of("a", original))}) {
                    String message = failure(cloner, graph).getMessage();
                    Assertions.assertTrue(message.contains("java.lang.String does not fit field "), message);
                    Assertions.assertTrue(message.contains(type.getName() + ".value:"), message);
                    Assertions.assertTrue(message.contains("check the copiers"), message);
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void field(CloningMode mode) {
        Val value = new Val();

        assertNamesField(mode, parent(new Parent(), value), value, Parent.class);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void inheritedField(CloningMode mode) {
        Val value = new Val();

        assertNamesField(mode, parent(new Child(), value), value, Parent.class);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void finalField(CloningMode mode) {
        Val value = new Val();

        assertNamesField(mode, new FinalField(value), value, FinalField.class);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void component(CloningMode mode) {
        Val value = new Val();

        assertNamesField(mode, new Component(1, "first", value), value, Component.class);
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void copyConstructor(CloningMode mode) {
        Val value = new Val();

        assertNamesField(mode, new Built(value), value, Built.class);
    }

    /**
     * The clone of the value is known after the object which references it is filled.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void fieldFilledLater(CloningMode mode) {
        for (Object original : new Object[] {new Parent(), new FinalField(new Val())}) {
            Val value = original instanceof FinalField ? ((FinalField) original).value : new Val();
            if (original instanceof Parent) {
                ((Parent) original).value = value;
            }
            value.back = original;
            for (boolean generated : new boolean[] {true, false}) {
                Cloner cloner = Cloners.builder().mode(mode).generatedCopiers(generated)
                    .copier(Val.class, (object, context) -> {
                        Object back = context.copy(((Val) object).back);
                        return context.register(new ArrayList<>(List.of(back)));
                    }).build();

                String message = failure(cloner, value).getMessage();

                Assertions.assertTrue(message.contains(".value:"), message);
            }
        }
    }

    /**
     * An exception of the code of the user is not taken for a field which does not fit.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void exceptionOfTheUser(CloningMode mode) {
        Val value = new Val();
        for (Object original : new Object[] {parent(new Child(), value), new FinalField(value),
            new Component(1, "first", value), new Built(value)}) {
            for (boolean generated : new boolean[] {true, false}) {
                Cloner cloner = Cloners.builder().mode(mode).generatedCopiers(generated)
                    .copier(Val.class, (object, context) -> {
                        throw new ClassCastException("own");
                    }).build();

                ClonerException e = failure(cloner, original);

                Assertions.assertEquals("Cannot copy an object of " + Val.class + ": java.lang.ClassCastException: own",
                    e.getMessage());
                Assertions.assertEquals("own", e.getCause().getMessage());
            }
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void exceptionOfTheUserInSecondPhase(CloningMode mode) {
        Val value = new Val();
        Cloner cloner = Cloners.builder().mode(mode).copier(Val.class, new TwoPhaseObjectCopier<Val>() {

            @Override
            public Val allocate(Val original) {
                return new Val();
            }

            @Override
            public void deepCopy(Val original, Val clone, CopyContext context) {
                throw new ClassCastException("own");
            }

        }).build();

        ClonerException e = failure(cloner, parent(new Child(), value));

        Assertions.assertEquals("Cannot copy an object of " + Val.class + ": java.lang.ClassCastException: own",
            e.getMessage());
    }

    /**
     * Many objects fail in several threads at once, and others wait for them.
     */
    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void typeIsAlwaysNamed(CloningMode mode) {
        List<Object> graph = new ArrayList<>();
        Fail shared = new Fail();
        for (int k = 0; k < 40; k++) {
            Link link = new Link();
            link.next = k % 2 == 0 ? new Component(k, k % 4 == 0 ? shared : new Fail(), null) : new Fail();
            graph.add(link);
        }
        Cloner single = Cloners.builder().mode(mode).copier(Fail.class, (original, context) -> {
            throw new IOException("single");
        }).build();
        Cloner task = Cloners.builder().mode(mode).copier(Fail.class, (original, context) -> {
            context.thenInvoke(() -> {
                throw new IOException("task");
            });
            return context.register(new Fail());
        }).build();

        for (int k = 0; k < 3000; k++) {
            Assertions.assertEquals("Cannot copy an object of " + Fail.class + ": java.io.IOException: single",
                failure(single, graph).getMessage());
            Assertions.assertEquals("Cannot copy an object of " + Fail.class + ": java.io.IOException: task",
                failure(task, graph).getMessage());
        }
    }

}
