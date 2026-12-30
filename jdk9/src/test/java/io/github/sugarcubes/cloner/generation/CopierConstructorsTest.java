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
package io.github.sugarcubes.cloner.generation;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Optional;
import java.util.function.Supplier;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class CopierConstructorsTest {

    static class Item {
    }

    private static final Supplier<Optional<MethodHandle>> NOT_CALLED = () -> {
        throw new AssertionError("defined again");
    };

    @Test
    void classNotDefinedWithoutUnsafeMayBeDefinedWithIt() throws Exception {
        MethodHandle constructor =
            MethodHandles.lookup().findConstructor(Item.class, MethodType.methodType(void.class));

        Assertions.assertFalse(CopierConstructors.get(Item.class, "A", false, Optional::empty).isPresent());
        Assertions.assertFalse(CopierConstructors.get(Item.class, "A", false, NOT_CALLED).isPresent());
        Assertions.assertSame(constructor,
            CopierConstructors.get(Item.class, "A", true, () -> Optional.of(constructor)).get());
        Assertions.assertSame(constructor, CopierConstructors.get(Item.class, "A", false, NOT_CALLED).get());
    }

    @Test
    void classNotDefinedWithUnsafeIsRemembered() {
        Assertions.assertFalse(CopierConstructors.get(Item.class, "B", true, Optional::empty).isPresent());
        Assertions.assertFalse(CopierConstructors.get(Item.class, "B", true, NOT_CALLED).isPresent());
        Assertions.assertFalse(CopierConstructors.get(Item.class, "B", false, NOT_CALLED).isPresent());
    }

}
