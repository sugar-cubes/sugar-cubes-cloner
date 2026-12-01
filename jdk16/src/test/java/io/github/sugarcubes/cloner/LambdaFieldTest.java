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
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Lambdas capturing nothing are shared, capturing lambdas are created by their constructors from copied values.
 */
class LambdaFieldTest {

    static class Holder {

        final Supplier<String> supplier;

        Holder(String value) {
            this.supplier = () -> value;
        }

    }

    static class Order {

        final List<String> lines = new ArrayList<>(Arrays.asList("a", "b"));

        // captures this
        final Supplier<Integer> count = () -> lines.size();

        // bound to the list of the order
        final Supplier<Integer> size = lines::size;

        final Function<String, String> stateless = String::trim;

    }

    @Test
    void lambdaCapturingNothingIsShared() {
        Order original = new Order();

        Order clone = Cloners.clone(original);

        Assertions.assertSame(original.stateless, clone.stateless);
    }

    @Test
    void capturingLambdaIsCopied() {
        Holder original = new Holder("x");

        Holder clone = Cloners.clone(original);

        Assertions.assertNotSame(original.supplier, clone.supplier);
        Assertions.assertSame(original.supplier.getClass(), clone.supplier.getClass());
        Assertions.assertEquals("x", clone.supplier.get());
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void capturedObjectsAreClones(CloningMode mode) {
        Order original = new Order();

        Order clone = Cloners.builder().mode(mode).build().clone(original);
        clone.lines.add("c");

        // the lambda of the clone captures the clone, a cycle through this
        Assertions.assertEquals(3, clone.count.get());
        Assertions.assertEquals(3, clone.size.get());
        Assertions.assertEquals(2, original.count.get());
        Assertions.assertEquals(2, original.size.get());
    }

    @Test
    void jdkLambdaIsCopied() {
        Comparator<String> original = Comparator.comparing(String::length);

        Comparator<String> clone = Cloners.clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertTrue(clone.compare("a", "bb") < 0);
    }

    @Test
    void lambdaCanBeShared() {
        Order original = new Order();

        Order clone = Cloners.builder().fieldAction(Order.class, "count", CopyAction.ORIGINAL).build().clone(original);

        Assertions.assertSame(original.count, clone.count);
        Assertions.assertNotSame(original.size, clone.size);
    }

}
