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

import java.util.function.Function;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CloneSlotTest {

    private static CloneSlot newSlot(String type) {
        Function<Object, CloneSlot> factory =
            "single".equals(type) ? SingleThreadCloneSlot::new : ConcurrentCloneSlot::new;
        return factory.apply(new Object());
    }

    @ParameterizedTest
    @ValueSource(strings = {"single", "concurrent"})
    void anObjectIsStartedOnce(String type) {
        CloneSlot slot = newSlot(type);

        Assertions.assertTrue(slot.isUnstarted());
        Assertions.assertTrue(slot.start());
        Assertions.assertFalse(slot.isUnstarted());
        Assertions.assertFalse(slot.start());
    }

    @ParameterizedTest
    @ValueSource(strings = {"single", "concurrent"})
    void aPostponedObjectIsStartedWhenItsBlockerExists(String type) {
        CloneSlot slot = newSlot(type);
        CloneSlot blocker = newSlot(type);
        Assertions.assertTrue(slot.start());

        slot.postpone(blocker);

        Assertions.assertTrue(slot.isUnstarted());
        Assertions.assertTrue(slot.isPostponed());
        Assertions.assertFalse(slot.start());

        slot.holeFilled(blocker);

        Assertions.assertTrue(slot.isUnstarted());
        Assertions.assertFalse(slot.isPostponed());
        Assertions.assertTrue(slot.start());
        Assertions.assertFalse(slot.start());
        Assertions.assertNotNull(slot.register(new Object()));
        Assertions.assertTrue(slot.isCreated());
        Assertions.assertFalse(slot.start());
    }

    @ParameterizedTest
    @ValueSource(strings = {"single", "concurrent"})
    void anObjectPostponedWithoutABlockerIsStartedAtOnce(String type) {
        CloneSlot slot = newSlot(type);
        Assertions.assertTrue(slot.start());

        slot.postpone(null);

        Assertions.assertTrue(slot.isUnstarted());
        Assertions.assertTrue(slot.start());
    }

    @ParameterizedTest
    @ValueSource(strings = {"single", "concurrent"})
    void aFailedObjectIsNotStarted(String type) {
        CloneSlot slot = newSlot(type);
        CloneSlot blocker = newSlot(type);
        Assertions.assertTrue(slot.start());
        slot.postpone(blocker);
        slot.holeFilled(blocker);

        slot.fail();

        Assertions.assertFalse(slot.start());
        Assertions.assertFalse(slot.isUnstarted());
    }

}
