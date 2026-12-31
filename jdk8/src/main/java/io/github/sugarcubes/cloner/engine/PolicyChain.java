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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.util.ClonerExceptionUtils;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Settings of the configuration asked one after another till one of them decides. Unlike
 * {@link CopyPolicy#compound(List)}, it tells {@link CopyAction#DEFAULT} set for this very type, field or object, which
 * is a decision, from the answer {@link CopyAction#DEFAULT} of a policy, which means that the policy does not decide.
 *
 * @param <I> input object type
 *
 * @author Maxim Butov
 */
final class PolicyChain<I> implements CopyPolicy<I> {

    /**
     * Settings, each returns {@code null} if it does not decide.
     */
    private final Function<I, CopyAction>[] settings;

    /**
     * Creates the chain.
     *
     * @param settings settings by their priority, each returns {@code null} if it does not decide
     */
    @SuppressWarnings("unchecked")
    PolicyChain(List<Function<I, CopyAction>> settings) {
        this.settings = settings.toArray(new Function[0]);
    }

    @Override
    public CopyAction getAction(I input) {
        CopyAction action = decide(input);
        return action != null ? action : CopyAction.DEFAULT;
    }

    @HotPath("every object with an object policy")
    private CopyAction decide(I input) {
        for (Function<I, CopyAction> setting : settings) {
            CopyAction action = setting.apply(input);
            if (action != null) {
                return action;
            }
        }
        return null;
    }

    /**
     * Returns what the policy decides.
     *
     * @param <I> input object type
     * @param policy policy
     * @param input input object
     * @return action, {@code null} if the policy does not decide
     * @throws ClonerException if the policy returns {@code null}
     */
    @HotPath("every object with an object policy")
    static <I> CopyAction decision(CopyPolicy<I> policy, I input) {
        if (policy instanceof PolicyChain) {
            return ((PolicyChain<I>) policy).decide(input);
        }
        CopyAction action = action(policy, input);
        return action == CopyAction.DEFAULT ? null : action;
    }

    /**
     * Asks a policy of the user.
     *
     * @param <I> input object type
     * @param policy policy
     * @param input input object
     * @return action, never {@code null}
     * @throws ClonerException if the policy returns {@code null}
     */
    @HotPath("every object with an object policy")
    static <I> CopyAction action(CopyPolicy<I> policy, I input) {
        CopyAction action = policy.getAction(input);
        if (action == null) {
            throw ClonerExceptionUtils.nullAction(policy, input);
        }
        return action;
    }

    /**
     * Returns the policy which asks the setting before the policy.
     *
     * @param <I> input object type
     * @param setting setting, returns {@code null} if it does not decide
     * @param policy policy
     * @return policy
     */
    static <I> CopyPolicy<I> prepend(Function<I, CopyAction> setting, CopyPolicy<I> policy) {
        List<Function<I, CopyAction>> settings = new ArrayList<>();
        settings.add(setting);
        if (policy instanceof PolicyChain) {
            settings.addAll(Arrays.asList(((PolicyChain<I>) policy).settings));
        }
        else {
            settings.add(input -> decision(policy, input));
        }
        return new PolicyChain<>(settings);
    }

    /**
     * Returns the policy which applies the action where the given policy does not decide.
     *
     * @param <I> input object type
     * @param policy policy
     * @param action action
     * @return policy
     */
    static <I> CopyPolicy<I> orElse(CopyPolicy<I> policy, CopyAction action) {
        return input -> {
            CopyAction decision = decision(policy, input);
            return decision != null ? decision : action;
        };
    }

}
