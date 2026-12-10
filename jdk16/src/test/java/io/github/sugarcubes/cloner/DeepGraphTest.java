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

import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;

/**
 * Graphs deeper than the stack of a thread: the levels which a mode copies by recursion end in a
 * {@link ClonerException}, not in a raw {@link StackOverflowError}, and the cloner works afterwards.
 *
 * @author Maxim Butov
 */
class DeepGraphTest {

    private static final int DEPTH = 200_000;

    /**
     * A list of records: every record is created by its constructor from the copied tail.
     */
    record Cons(Object head, Cons tail) {
    }

    /**
     * A list of objects copied by their fields.
     */
    static final class Node {

        Node next;

    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void chainOfRecordsDeeperThanTheStackIsReported(CloningMode mode) {
        Cons chain = null;
        for (int k = 0; k < DEPTH; k++) {
            chain = new Cons(k, chain);
        }
        Cloner cloner = Cloners.builder().mode(mode).build();
        Cons deep = chain;

        ClonerException e = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(deep));

        assertThat(e.getMessage(), containsString("too deep for the stack"));
        assertThat(e.getCause(), instanceOf(StackOverflowError.class));
        assertThat(cloner.clone(new Cons(List.of(1), new Cons(2, null))), is(new Cons(List.of(1), new Cons(2, null))));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void chainOfObjectsIsLimitedByTheStackInTheRecursiveModeOnly(CloningMode mode) {
        Node chain = null;
        for (int k = 0; k < DEPTH; k++) {
            Node node = new Node();
            node.next = chain;
            chain = node;
        }
        Cloner cloner = Cloners.builder().mode(mode).build();
        Node deep = chain;

        if (mode == CloningMode.RECURSIVE) {
            ClonerException e = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(deep));
            assertThat(e.getCause(), instanceOf(StackOverflowError.class));
        }
        else {
            int length = 0;
            for (Node node = cloner.clone(deep); node != null; node = node.next) {
                length++;
            }
            assertThat(length, is(DEPTH));
        }
    }

}
