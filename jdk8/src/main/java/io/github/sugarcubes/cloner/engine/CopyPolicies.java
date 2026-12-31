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

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.util.ClassUtils;

/**
 * Policies of the configuration of {@link io.github.sugarcubes.cloner.ReflectionClonerBuilder}: a custom policy, the
 * actions of single objects, types and fields and of predicates, then the annotations of the types and fields. The action
 * {@link CopyAction#DEFAULT} of a single object, type or field is a decision: what comes after it is not asked.
 *
 * @author Maxim Butov
 */
public final class CopyPolicies {

    private CopyPolicies() {
    }

    /**
     * Returns the policy of objects.
     *
     * @param policy custom policy or {@code null}
     * @param actions actions of single objects
     * @return policy, {@code null} if there is neither a policy nor actions: the copiers do not depend on the objects
     */
    public static CopyPolicy<Object> objectPolicy(CopyPolicy<Object> policy, Map<Object, CopyAction> actions) {
        // by identity: objects of the graph are matched without calling their equals() and hashCode()
        return policy != null || !actions.isEmpty()
            ? new PolicyChain<>(settings(policy, actions, IdentityHashMap::new)) : null;
    }

    /**
     * Returns the policy of types: the custom policy, the actions of single types and of predicates, the annotations.
     *
     * @param policy custom policy or {@code null}
     * @param actions actions of single types
     * @param namedActions actions of single types by their names
     * @param predicateActions actions of the types matching predicates
     * @return policy
     */
    public static CopyPolicy<Class<?>> typePolicy(CopyPolicy<Class<?>> policy, Map<Class<?>, CopyAction> actions,
        Map<String, CopyAction> namedActions, Map<Predicate<Class<?>>, CopyAction> predicateActions) {
        List<Function<Class<?>, CopyAction>> settings = settings(policy, actions, LinkedHashMap::new);
        if (!namedActions.isEmpty()) {
            ExactPolicy<String> names = new ExactPolicy<>(namedActions);
            settings.add(type -> names.find(type.getName()));
        }
        return withFallback(settings, predicateActions, new AnnotatedTypeCopyPolicy());
    }

    /**
     * Returns the policy of fields: the custom policy, the actions of single fields and of predicates, the annotations.
     * The custom policy and the predicates are not asked about the fields declared by classes of the JDK: they are
     * written for the classes of the application, and e.g. the collections keep their content in transient fields.
     *
     * @param policy custom policy or {@code null}
     * @param actions actions of single fields
     * @param predicateActions actions of the fields matching predicates
     * @return policy
     */
    public static CopyPolicy<Field> fieldPolicy(CopyPolicy<Field> policy, Map<Field, CopyAction> actions,
        Map<Predicate<Field>, CopyAction> predicateActions) {
        CopyPolicy<Field> ownFields = policy == null ? null
            : field -> isOfJdk(field) ? CopyAction.DEFAULT : PolicyChain.action(policy, field);
        Map<Predicate<Field>, CopyAction> ownPredicates = new LinkedHashMap<>();
        predicateActions.forEach((predicate, action) ->
            ownPredicates.put(field -> !isOfJdk(field) && predicate.test(field), action));
        return withFallback(settings(ownFields, actions, LinkedHashMap::new), ownPredicates,
            new AnnotatedFieldCopyPolicy());
    }

    /**
     * Checks whether the field is declared by a class of the JDK: only the settings of single fields apply to it.
     *
     * @param field field
     * @return {@code true} for a field of a class of the JDK
     */
    static boolean isOfJdk(Field field) {
        return ClassUtils.isJdkClass(field.getDeclaringClass());
    }

    /**
     * Returns the settings which have priority over the predicates: the custom policy, then the actions of single inputs.
     */
    private static <I> List<Function<I, CopyAction>> settings(CopyPolicy<I> policy, Map<I, CopyAction> actions,
        Function<Map<I, CopyAction>, Map<I, CopyAction>> mapCopyConstructor) {
        List<Function<I, CopyAction>> settings = new ArrayList<>();
        if (policy != null) {
            settings.add(input -> PolicyChain.decision(policy, input));
        }
        if (!actions.isEmpty()) {
            settings.add(new ExactPolicy<>(actions, mapCopyConstructor)::find);
        }
        return settings;
    }

    private static <I> CopyPolicy<I> withFallback(List<Function<I, CopyAction>> settings,
        Map<Predicate<I>, CopyAction> predicateActions, CopyPolicy<I> annotations) {
        if (!predicateActions.isEmpty()) {
            PredicatePolicy<I> predicates = new PredicatePolicy<>(predicateActions);
            settings.add(input -> PolicyChain.decision(predicates, input));
        }
        settings.add(input -> PolicyChain.decision(annotations, input));
        return new PolicyChain<>(settings);
    }

}
