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

import java.text.NumberFormat;
import java.util.Locale;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * Tests of the compact number format, which keeps a digit list of the JDK in a field.
 *
 * @author Maxim Butov
 */
class CompactNumberFormatTest {

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void compactNumberFormatIsCopied(CloningMode mode) {
        NumberFormat original = NumberFormat.getCompactNumberInstance(Locale.US, NumberFormat.Style.SHORT);

        NumberFormat clone = Cloners.builder().mode(mode).build().clone(original);

        Assertions.assertNotSame(original, clone);
        Assertions.assertEquals(original.format(12500), clone.format(12500));
    }

}
