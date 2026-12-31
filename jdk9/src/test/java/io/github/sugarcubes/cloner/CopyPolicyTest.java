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
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import io.github.sugarcubes.cloner.engine.AnnotatedTypeCopyPolicy;

class CopyPolicyTest {

    /**
     * All instances are equal, the calls of {@link #hashCode()} are counted.
     */
    static final class AllEqual {

        static final AtomicInteger HASH_CODES = new AtomicInteger();

        @Override
        public boolean equals(Object obj) {
            return obj instanceof AllEqual;
        }

        @Override
        public int hashCode() {
            HASH_CODES.incrementAndGet();
            return 0;
        }

    }

    @Test
    void compoundSkipsDefaultPolicies() {
        CopyPolicy<Object> clear = input -> CopyAction.CLEAR;

        CopyPolicy<Object> compound = CopyPolicy.compound(Arrays.asList(CopyPolicy.defaultPolicy(), clear));

        Assertions.assertEquals(CopyAction.CLEAR, compound.getAction(new Object()));
    }

    @Test
    void compoundTakesFirstNonDefaultAction() {
        CopyPolicy<Object> compound = CopyPolicy.compound(Arrays.asList(
            input -> CopyAction.DEFAULT, input -> CopyAction.CLEAR, input -> CopyAction.ORIGINAL));

        Assertions.assertEquals(CopyAction.CLEAR, compound.getAction(new Object()));
    }

    @ParameterizedTest
    @EnumSource(CloningMode.class)
    void objectActionMatchesByIdentity(CloningMode mode) {
        AllEqual shared = new AllEqual();
        List<AllEqual> original = new ArrayList<>(Arrays.asList(shared, new AllEqual()));
        Cloner cloner = Cloners.builder().mode(mode).objectAction(shared, CopyAction.ORIGINAL).build();
        AllEqual.HASH_CODES.set(0);

        List<AllEqual> clone = cloner.clone(original);

        Assertions.assertSame(shared, clone.get(0));
        Assertions.assertNotSame(original.get(1), clone.get(1));
        Assertions.assertEquals(0, AllEqual.HASH_CODES.get());
    }

    static class Secret {

        final int[] code = {1};

    }

    static class Holder {

        final Secret secret = new Secret();

    }

    /**
     * A policy which forgets the inputs it does not know.
     */
    static final class Forgetful<I> implements CopyPolicy<I> {

        private final Map<I, CopyAction> actions = new HashMap<>();

        @Override
        public CopyAction getAction(I input) {
            return actions.get(input);
        }

    }

    static Stream<Arguments> forgetfulPolicies() {
        CopyPolicy<Class<?>> clear = type -> type == Secret.class ? CopyAction.CLEAR : CopyAction.DEFAULT;
        return Arrays.stream(CloningMode.values()).flatMap(mode -> Stream.of(
            Arguments.of(mode, Cloners.builder().typePolicy(new Forgetful<>()), Holder.class.toString()),
            Arguments.of(mode, Cloners.builder().fieldPolicy(new Forgetful<>()), "Holder.secret"),
            Arguments.of(mode, Cloners.builder().objectPolicy(new Forgetful<>()), "an object of " + Holder.class),
            Arguments.of(mode, Cloners.builder().typePolicy(CopyPolicy.compound(new Forgetful<>(), clear)),
                Holder.class.toString()),
            Arguments.of(mode, Cloners.builder().typePolicy(new Forgetful<>()).typeAction(Secret.class, CopyAction.CLEAR),
                Holder.class.toString())));
    }

    @ParameterizedTest
    @MethodSource("forgetfulPolicies")
    void policyWhichReturnsNullFails(CloningMode mode, ReflectionClonerBuilder builder, String input) {
        Cloner cloner = builder.mode(mode).build();

        ClonerException e = Assertions.assertThrows(ClonerException.class, () -> cloner.clone(new Holder()));

        Assertions.assertTrue(e.getMessage().contains(Forgetful.class.getName() + " returned null for "),
            e.getMessage());
        Assertions.assertTrue(e.getMessage().contains(input), e.getMessage());
    }

    @TypePolicy(value = CopyAction.ORIGINAL, applyToSubtypes = true)
    interface Shared {
    }

    @TypePolicy(CopyAction.CLEAR)
    interface NotForSubtypes {
    }

    interface SubShared extends NotForSubtypes, Shared {
    }

    @TypePolicy(value = CopyAction.CLEAR, applyToSubtypes = true)
    static class Cleared {
    }

    static class Implementation implements SubShared {
    }

    static class SubImplementation extends Implementation {
    }

    static class ClearedImplementation extends Cleared implements Shared {
    }

    @Test
    void annotationOfInterfaceAppliesToImplementations() {
        CopyPolicy<Class<?>> policy = new AnnotatedTypeCopyPolicy();

        Assertions.assertEquals(CopyAction.ORIGINAL, policy.getAction(Implementation.class));
        Assertions.assertEquals(CopyAction.ORIGINAL, policy.getAction(SubImplementation.class));
        Assertions.assertEquals(CopyAction.CLEAR, policy.getAction(ClearedImplementation.class));
        Assertions.assertEquals(CopyAction.DEFAULT, policy.getAction(ArrayList.class));
    }

}
