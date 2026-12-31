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

import java.util.Map;

import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.util.Checks;

/**
 * The constants of enums are values, as primitive values are: always shared, whatever the settings of types and of
 * objects say. A setting of one enum or of its constant which says something else is an error; the settings which match
 * types and objects (policies, predicates, annotations) are not asked about enums. The settings of fields apply to
 * the fields which hold constants.
 *
 * @author Maxim Butov
 */
public final class EnumSettings {

    private EnumSettings() {
    }

    /**
     * Tells whether the instances of the type are constants of enums: an enum, the class of a constant with a body or
     * {@link Enum} itself.
     *
     * @param type type
     * @return {@code true} if the instances are constants of enums
     */
    static boolean isEnum(Class<?> type) {
        return Enum.class.isAssignableFrom(type);
    }

    /**
     * Checks a setting of one type.
     *
     * @param type type
     * @param setting what is set, e.g. "a copier"
     * @throws IllegalArgumentException if the type is an enum
     */
    public static void check(Class<?> type, String setting) {
        Checks.illegalArg(isEnum(type), "Cannot set %s for the enum %s: the constants of enums are always shared, as "
            + "primitive values are. To change the value of a field use fieldAction() or fieldValue().", setting,
            type.getName());
    }

    /**
     * Checks the action of one type.
     *
     * @param type type
     * @param action action
     * @throws IllegalArgumentException if the type is an enum and the action does not share its constants
     */
    public static void check(Class<?> type, CopyAction action) {
        if (action == CopyAction.CLEAR) {
            check(type, "the action CLEAR");
        }
    }

    /**
     * Returns the policy of types which shares the constants of enums, whatever the given one says. An action by the
     * name of a class is checked here: the builder does not know whether the name is the one of an enum.
     *
     * @param namedActions actions of single types by their names
     * @param policy policy of the other types
     * @return policy
     */
    public static CopyPolicy<Class<?>> ofTypes(Map<String, CopyAction> namedActions, CopyPolicy<Class<?>> policy) {
        ExactPolicy<String> names = new ExactPolicy<>(namedActions);
        return PolicyChain.prepend(type -> {
            if (!isEnum(type)) {
                return null;
            }
            check(type, names.getAction(type.getName()));
            return CopyAction.ORIGINAL;
        }, policy);
    }

    /**
     * Returns the policy of objects which shares the constants of enums, whatever the given one says.
     *
     * @param policy policy of the other objects or {@code null}
     * @return policy, {@code null} if there is none
     */
    public static CopyPolicy<Object> ofObjects(CopyPolicy<Object> policy) {
        return policy != null
            ? PolicyChain.prepend(object -> object instanceof Enum ? CopyAction.ORIGINAL : null, policy) : null;
    }

}
