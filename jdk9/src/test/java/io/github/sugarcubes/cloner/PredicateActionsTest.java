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
import java.util.RandomAccess;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.sameInstance;

/**
 * Tests of the actions of the type predicates which match the same type.
 *
 * @author Maxim Butov
 */
public class PredicateActionsTest {

    @Test
    void predicatesWithTheSameActionAgree() {
        List<Object> list = new ArrayList<>();
        Cloner cloner = Cloners.builder()
            .typeAction(Predicates.subclass(List.class), CopyAction.ORIGINAL)
            .typeAction(Predicates.subclass(RandomAccess.class), CopyAction.ORIGINAL)
            .build();
        assertThat(cloner.clone(list), sameInstance(list));
    }

    @Test
    void predicatesWithDifferentActionsConflict() {
        Cloner cloner = Cloners.builder()
            .typeAction(Predicates.subclass(List.class), CopyAction.ORIGINAL)
            .typeAction(Predicates.subclass(RandomAccess.class), CopyAction.CLEAR)
            .build();
        ClonerException e = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(new ArrayList<>()));
        assertThat(e.getMessage(), containsString("Multiple actions found"));
    }

}
