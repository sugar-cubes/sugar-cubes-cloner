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

import org.junit.jupiter.api.Test;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;

/**
 * Tests shallow mode.
 *
 * @author Maxim Butov
 */
public class ShallowCloneTest {

    static class Super {
        Object superInner = new Object();
    }

    static class Shallow extends Super {
        Object inner = new Object();
    }

    static class Outer {
        Shallow shallow = new Shallow();
    }

    @Test
    void testShallow() {
        Cloner cloner = Cloners.builder().shallow(Shallow.class).build();

        Outer original = new Outer();
        Outer clone = cloner.clone(original);

        assertThat(clone, not(sameInstance(original)));
        assertThat(clone.shallow, not(sameInstance(original.shallow)));
        assertThat(clone.shallow.inner, sameInstance(original.shallow.inner));
        assertThat(clone.shallow.superInner, sameInstance(original.shallow.superInner));

        Super originalSuper = new Super();
        Super cloneSuper = cloner.clone(originalSuper);

        assertThat(cloneSuper, not(sameInstance(originalSuper)));
        assertThat(cloneSuper.superInner, not(sameInstance(originalSuper.superInner)));
    }

    @Test
    void builderChangedAfterBuildDoesNotChangeCloner() {
        // a shallow type: the cloner gets its own provider
        ReflectionClonerBuilder builder = Cloners.builder().shallow(Outer.class);
        Cloner cloner = builder.build();
        builder.shallow(Shallow.class);
        Shallow original = new Shallow();

        Shallow clone = cloner.clone(original);

        assertThat(clone.inner, not(sameInstance(original.inner)));
    }

    @Test
    void shallowArrayTypeSharesItsElements() {
        Cloner cloner = Cloners.builder().shallow(Object[].class).build();
        Object[] objects = {new Object(), new Object[] {new Object()}};
        StringBuilder[] builders = {new StringBuilder("a")};
        Object[] original = {objects, builders};

        Object[] clone = cloner.clone(original);

        // the array is copied, its elements are not
        assertThat(clone, not(sameInstance(original)));
        assertThat(clone[0], sameInstance(original[0]));
        assertThat(clone[1], sameInstance(original[1]));
        // also when the array is met in another one
        Object[] nested = cloner.clone(new Object[][] {objects})[0];
        assertThat(nested, not(sameInstance(objects)));
        assertThat(nested[0], sameInstance(objects[0]));
        // an array of another type is copied as usual
        StringBuilder[] copied = cloner.clone(builders);
        assertThat(copied[0], not(sameInstance(builders[0])));
    }

}
