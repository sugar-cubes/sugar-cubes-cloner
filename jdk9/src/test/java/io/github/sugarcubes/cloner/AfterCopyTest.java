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
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Tasks invoked after the graph is copied, see {@link CopyContext#afterCopy(java.util.concurrent.Callable)}.
 */
class AfterCopyTest {

    static final class Part {

        List<String> names = new ArrayList<>(List.of("a", "b"));

    }

    /**
     * Its copier copies the part in a task, which registers another task.
     */
    static final class Box {

        Part part = new Part();

        boolean nested;

    }

    static final class BoxCopier implements ObjectCopier<Box> {

        @Override
        public Box copy(Box original, CopyContext context) {
            Box clone = context.register(new Box());
            clone.part = null;
            context.afterCopy(() -> {
                clone.part = context.copy(original.part);
                context.afterCopy(() -> clone.nested = true);
                return null;
            });
            return clone;
        }

    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void tasksCopyObjectsAndRegisterTasks(CloningMode mode) {
        Box original = new Box();

        Box clone = Cloners.builder().mode(mode).copier(Box.class, new BoxCopier()).build().clone(original);

        Assertions.assertNotSame(original.part, clone.part);
        Assertions.assertEquals(original.part.names, clone.part.names);
        Assertions.assertNotSame(original.part.names, clone.part.names);
        Assertions.assertTrue(clone.nested);
    }

}
