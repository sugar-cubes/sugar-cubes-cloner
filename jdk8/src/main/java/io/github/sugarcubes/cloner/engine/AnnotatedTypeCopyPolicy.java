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

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.TypePolicy;

/**
 * Type copy policy based on annotations.
 *
 * @author Maxim Butov
 */
public class AnnotatedTypeCopyPolicy implements CopyPolicy<Class<?>> {

    @Override
    public CopyAction getAction(Class<?> type) {
        TypePolicy annotation = type.getDeclaredAnnotation(TypePolicy.class);
        if (annotation != null) {
            return annotation.value();
        }
        for (Class<?> t = type; (t = t.getSuperclass()) != null; ) {
            CopyAction action = actionForSubtypes(t);
            if (action != null) {
                return action;
            }
        }
        for (Class<?> t = type; t != null; t = t.getSuperclass()) {
            CopyAction action = actionOfInterfaces(t);
            if (action != null) {
                return action;
            }
        }
        return CopyAction.DEFAULT;
    }

    /**
     * Returns the action of the nearest annotated interface among those which the type declares and their super
     * interfaces.
     */
    private static CopyAction actionOfInterfaces(Class<?> type) {
        Deque<Class<?>> interfaces = new ArrayDeque<>(Arrays.asList(type.getInterfaces()));
        while (!interfaces.isEmpty()) {
            Class<?> next = interfaces.remove();
            CopyAction action = actionForSubtypes(next);
            if (action != null) {
                return action;
            }
            interfaces.addAll(Arrays.asList(next.getInterfaces()));
        }
        return null;
    }

    private static CopyAction actionForSubtypes(Class<?> type) {
        TypePolicy annotation = type.getDeclaredAnnotation(TypePolicy.class);
        return annotation != null && annotation.applyToSubtypes() ? annotation.value() : null;
    }

}
