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
import java.util.Collections;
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
 * actions of single objects, types and fields and of predicates, then the annotations of the types and fields.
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
            ? compound(policy, actions, IdentityHashMap::new, Collections.emptyMap(), null) : null;
    }

    /**
     * Returns the policy of types: the custom policy, the actions of single types and of predicates, the annotations.
     *
     * @param policy custom policy or {@code null}
     * @param actions actions of single types
     * @param predicateActions actions of the types matching predicates
     * @return policy
     */
    public static CopyPolicy<Class<?>> typePolicy(CopyPolicy<Class<?>> policy, Map<Class<?>, CopyAction> actions,
        Map<Predicate<Class<?>>, CopyAction> predicateActions) {
        return compound(policy, actions, LinkedHashMap::new, predicateActions, new AnnotatedTypeCopyPolicy());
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
            : field -> isOfJdk(field) ? CopyAction.DEFAULT : policy.getAction(field);
        Map<Predicate<Field>, CopyAction> ownPredicates = new LinkedHashMap<>();
        predicateActions.forEach((predicate, action) ->
            ownPredicates.put(field -> !isOfJdk(field) && predicate.test(field), action));
        return compound(ownFields, actions, LinkedHashMap::new, ownPredicates, new AnnotatedFieldCopyPolicy());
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

    private static <I> CopyPolicy<I> compound(CopyPolicy<I> policy, Map<I, CopyAction> actions,
        Function<Map<I, CopyAction>, Map<I, CopyAction>> mapCopyConstructor,
        Map<Predicate<I>, CopyAction> predicateActions, CopyPolicy<I> fallback) {
        List<CopyPolicy<I>> policies = new ArrayList<>();
        if (policy != null) {
            policies.add(policy);
        }
        if (!actions.isEmpty()) {
            policies.add(new ExactPolicy<>(actions, mapCopyConstructor));
        }
        if (!predicateActions.isEmpty()) {
            policies.add(new PredicatePolicy<>(predicateActions));
        }
        if (fallback != null) {
            policies.add(fallback);
        }
        return CopyPolicy.compound(policies);
    }

}
