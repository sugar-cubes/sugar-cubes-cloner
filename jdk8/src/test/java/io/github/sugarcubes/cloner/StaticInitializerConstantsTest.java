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

import java.util.EnumMap;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Constants of a class read while the class is being initialized: its static initializer clones an object of the
 * class before all its constants are set. The clones made later share all the constants.
 */
class StaticInitializerConstantsTest {

    static final class Options {

        int retries;

    }

    /**
     * Cloners of the modes, used by the static initializer of {@link SelfCopying} and after it.
     */
    private static final Map<CloningMode, Cloner> CLONERS = new EnumMap<>(CloningMode.class);

    static {
        for (CloningMode mode : CloningMode.values()) {
            CLONERS.put(mode, Cloners.builder().mode(mode).build());
        }
    }

    /**
     * Clones its object in its static initializer, before its last constant is set.
     */
    static final class SelfCopying {

        static final Options FIRST = new Options();

        static final Map<CloningMode, SelfCopying> EARLY = new EnumMap<>(CloningMode.class);

        static {
            CLONERS.forEach((mode, cloner) -> EARLY.put(mode, cloner.clone(new SelfCopying())));
        }

        static final Options LAST = new Options();

        Options first = FIRST;

        Options last = LAST;

    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void constantsSetAfterTheCloneInTheStaticInitializerAreShared(CloningMode mode) {
        Cloner cloner = CLONERS.get(mode);
        // the class is initialized by this thread, a copy context reused by the cloner has met it then
        for (int k = 0; k < 2; k++) {
            SelfCopying clone = cloner.clone(new SelfCopying());

            Assertions.assertSame(SelfCopying.FIRST, clone.first, "copy " + k);
            Assertions.assertSame(SelfCopying.LAST, clone.last, "copy " + k);
        }
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void cloneInTheStaticInitializerSharesTheConstantsSetBeforeIt(CloningMode mode) {
        SelfCopying early = SelfCopying.EARLY.get(mode);

        Assertions.assertSame(SelfCopying.FIRST, early.first);
        Assertions.assertNull(early.last);
    }

}
