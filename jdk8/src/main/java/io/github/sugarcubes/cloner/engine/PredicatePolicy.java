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

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collector;
import java.util.stream.Stream;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.Predicates;

/**
 * Copy policy based on predicates. This implementation is slower than {@link ExactPolicy} but it is more flexible.
 *
 * @author Maxim Butov
 * @see Predicates
 * @see ExactPolicy
 */
public class PredicatePolicy<I> extends AbstractMappedPolicy<I, Predicate<I>> {

    /**
     * Collector for the stream of copy actions.
     */
    private static final Collector<CopyAction, ?, CopyAction> ACTION_COLLECTOR = Collector.of(ActionState::new,
        ActionState::accumulate, ActionState::combine, state -> state.action, Collector.Characteristics.UNORDERED);

    /**
     * Creates predicate based policy with one entry.
     *
     * @param predicate predicate
     * @param action action
     */
    public PredicatePolicy(Predicate<I> predicate, CopyAction action) {
        this(Collections.singletonMap(predicate, action));
    }

    /**
     * Creates predicate based policy.
     *
     * @param map map (predicate, action)
     */
    public PredicatePolicy(Map<Predicate<I>, CopyAction> map) {
        super(map);
    }

    /**
     * Creates predicate based policy.
     *
     * @param map map (predicate, action)
     * @param mapCopyConstructor copy constructor of map as method reference
     */
    public PredicatePolicy(Map<Predicate<I>, CopyAction> map,
        Function<Map<Predicate<I>, CopyAction>, Map<Predicate<I>, CopyAction>> mapCopyConstructor) {
        super(map, mapCopyConstructor);
    }

    @Override
    // the internal exception only carries the actions to the message
    @SuppressWarnings("PMD.PreserveStackTrace")
    public CopyAction getAction(I input) {
        Stream<CopyAction> actions = entrySet().stream()
            .filter(e -> e.getKey().test(input))
            .map(Map.Entry::getValue);
        try {
            return actions.collect(ACTION_COLLECTOR);
        }
        catch (MultipleActionException e) {
            throw new ClonerException(String.format("Multiple actions found for %s: %s.", input, e.actions));
        }
    }

    static class MultipleActionException extends IllegalStateException {

        private static final long serialVersionUID = 1L;

        final List<CopyAction> actions;

        MultipleActionException(CopyAction... actions) {
            this.actions = Arrays.asList(actions);
        }

    }

    static class ActionState {

        CopyAction action = CopyAction.DEFAULT;

        void accumulate(CopyAction next) {
            // predicates which agree are not a conflict, e.g. a type and an interface of it shared
            if (next != CopyAction.DEFAULT && next != action) {
                if (action != CopyAction.DEFAULT) {
                    throw new MultipleActionException(action, next);
                }
                action = next;
            }
        }

        ActionState combine(ActionState other) {
            accumulate(other.action);
            return this;
        }

    }

}
