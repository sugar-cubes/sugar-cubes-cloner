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

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Lists of {@link Stream#toList()} accept the question about {@code null}, lists of {@link List#of} do not: the clone
 * is a list of the same kind.
 */
class StreamToListTest {

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3})
    void cloneOfStreamListAnswersAboutNull(int size) {
        List<StringBuilder> original = Stream.of("a", "b", "c").limit(size).map(StringBuilder::new).toList();
        Assertions.assertFalse(original.contains(null));

        List<?> clone = (List<?>) Cloners.clone(new Object[] {original})[0];

        Assertions.assertEquals(size, clone.size());
        Assertions.assertFalse(clone.contains(null));
        Assertions.assertEquals(-1, clone.indexOf(null));
        if (size > 0) {
            Assertions.assertNotSame(original.get(0), clone.get(0));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3})
    void cloneOfListOfRefusesNull(int size) {
        List<StringBuilder> original = List.copyOf(Stream.of("a", "b", "c").limit(size).map(StringBuilder::new).toList());
        Assertions.assertThrows(NullPointerException.class, () -> original.contains(null));

        List<?> clone = (List<?>) Cloners.clone(new Object[] {original})[0];

        Assertions.assertEquals(size, clone.size());
        Assertions.assertThrows(NullPointerException.class, () -> clone.contains(null));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void cloneOfStreamListKeepsNulls(int size) {
        List<String> original = Stream.of(null, "b", "c").limit(size).toList();

        List<?> clone = (List<?>) Cloners.clone(new Object[] {original})[0];

        Assertions.assertEquals(Arrays.asList(original.toArray()), clone);
        Assertions.assertTrue(clone.contains(null));
    }

}
