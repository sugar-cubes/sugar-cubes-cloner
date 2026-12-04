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

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Tests of the stack traces of cloned throwables: the JVM builds the elements of a stack trace from the field
 * {@code backtrace} when they are first asked for, until then the field {@code stackTrace} is an empty array compared
 * by identity.
 *
 * @author Maxim Butov
 */
class StackTraceTest {

    static class Failure extends IllegalStateException {

        private static final long serialVersionUID = 1L;

        final String detail;

        Failure(String detail, Throwable cause) {
            super(detail, cause);
            this.detail = detail;
        }

    }

    static class Silent extends Exception {

        private static final long serialVersionUID = 1L;

        Silent() {
            super("silent", null, false, false);
        }

    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void cloneHasStackTraceNotAskedForBefore(CloningMode mode) {
        Failure original = new Failure("failure", new RuntimeException("cause"));

        Failure clone = Cloners.builder().mode(mode).build().clone(original);

        Assertions.assertArrayEquals(original.getStackTrace(), clone.getStackTrace());
        Assertions.assertTrue(clone.getStackTrace().length > 0);
        Assertions.assertArrayEquals(original.getCause().getStackTrace(), clone.getCause().getStackTrace());
        Assertions.assertEquals("failure", clone.detail);
    }

    @Test
    void throwableWithoutStackTrace() {
        Silent clone = Cloners.builder().build().clone(new Silent());

        Assertions.assertEquals(0, clone.getStackTrace().length);
    }

}
