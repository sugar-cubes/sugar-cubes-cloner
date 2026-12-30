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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;
import java.util.function.Supplier;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Mistakes of custom copiers are reported by the class and the identity of the original, not by its
 * {@code toString()}, which may fail or walk a large graph.
 */
class CopierMistakesTest {

    static final class Loud {

        @Override
        public String toString() {
            throw new UnsupportedOperationException("toString() of the original was called");
        }

    }

    static final class Silent implements Copyable<Silent> {

        @Override
        public Silent copy(CopyContext context) {
            // does not register the clone
            return new Silent();
        }

        @Override
        public String toString() {
            throw new UnsupportedOperationException("toString() of the original was called");
        }

    }

    @Test
    void copierWhichReturnsNull() {
        Cloner cloner = Cloners.builder().copier(Loud.class, (original, context) -> null).build();

        ClonerException e = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(new Loud()));

        Assertions.assertTrue(e.getMessage().contains("Non-null clone expected for " + Loud.class.getName() + "@"),
            e.getMessage());
    }

    @Test
    void copyableWhichDoesNotRegister() {
        ClonerException e = Assertions.assertThrows(ClonerException.class, () -> Cloners.clone(new Silent()));

        Assertions.assertTrue(e.getMessage().contains("Registration mismatch when cloning " + Silent.class.getName()
            + "@"), e.getMessage());
    }

    static class Base implements Copyable<Base> {

        @Override
        public Base copy(CopyContext context) {
            return context.register(new Base());
        }

    }

    static class Sub extends Base {

        // does not override copy()
        Object extra;

    }

    static class FinalHolder {

        final Sub value;

        FinalHolder(Sub value) {
            this.value = value;
        }

    }

    static class Holder {

        Sub value = new Sub();

        Base base = value;

    }

    static class ListHolder {

        final List<Object> list = new LinkedList<>(Arrays.asList("a"));

    }

    private static void assertDoesNotFit(Supplier<ReflectionClonerBuilder> builders, Object original) {
        for (CloningMode mode : new CloningMode[] {CloningMode.SEQUENTIAL, CloningMode.RECURSIVE}) {
            Cloner cloner = builders.get().mode(mode).build();
            Assertions.assertThrows(ClonerException.class, () -> cloner.clone(original), mode.toString());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void cloneOfWrongClass(boolean generated) {
        assertDoesNotFit(() -> Cloners.builder().generatedCopiers(generated), new FinalHolder(new Sub()));
        assertDoesNotFit(() -> Cloners.builder().generatedCopiers(generated), new Holder());

        FinalHolder original = new FinalHolder(new Sub());
        assertDoesNotFit(() -> Cloners.builder().generatedCopiers(generated).clone(original.value, "clone"), original);
        assertDoesNotFit(() -> Cloners.builder().generatedCopiers(generated)
            .copier(Sub.class, (object, context) -> context.register(new ArrayList<>())), original);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void cloneOfAnotherClassWhichFits(boolean generated) {
        Cloner cloner = Cloners.builder().generatedCopiers(generated)
            .copier(LinkedList.class, (object, context) -> context.register(new ArrayList<>((List<?>) object)))
            .build();

        List<Object> clone = cloner.clone(new ListHolder()).list;

        Assertions.assertEquals(ArrayList.class, clone.getClass());
        Assertions.assertEquals(Arrays.asList("a"), clone);
    }

}
