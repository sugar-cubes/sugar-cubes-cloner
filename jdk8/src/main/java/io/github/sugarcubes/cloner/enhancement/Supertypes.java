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
package io.github.sugarcubes.cloner.enhancement;

import java.util.HashSet;
import java.util.Set;

/**
 * Walk over the supertypes of a class, for one question.
 *
 * @author Maxim Butov
 */
final class Supertypes {

    private final ClassHierarchy hierarchy;

    private final Set<String> visited = new HashSet<>();

    /**
     * Constructor.
     *
     * @param hierarchy hierarchy which finds the classes
     */
    Supertypes(ClassHierarchy hierarchy) {
        this.hierarchy = hierarchy;
    }

    /**
     * Tells whether the class implements the interface.
     *
     * @param name internal name of the class
     * @param interfaceName internal name of the interface
     * @return {@code true} or {@code false}, {@code null} if a supertype is not found
     */
    Boolean implementsInterface(String name, String interfaceName) {
        if (interfaceName.equals(name)) {
            return true;
        }
        if (!visited.add(name)) {
            return false;
        }
        ClassInfo info = hierarchy.find(name);
        if (info == null) {
            return null;
        }
        boolean unknown = false;
        for (String type : info.getInterfaces()) {
            Boolean implemented = implementsInterface(type, interfaceName);
            if (Boolean.TRUE.equals(implemented)) {
                return true;
            }
            unknown |= implemented == null;
        }
        if (info.getSuperName() != null) {
            Boolean implemented = implementsInterface(info.getSuperName(), interfaceName);
            if (Boolean.TRUE.equals(implemented)) {
                return true;
            }
            unknown |= implemented == null;
        }
        return unknown ? null : false;
    }

}
