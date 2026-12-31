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

import java.util.Optional;

/**
 * The copy constructor of the superclass, which the one of a class calls.
 *
 * @author Maxim Butov
 */
final class SuperConstructors {

    private SuperConstructors() {
    }

    /**
     * Returns the marker of the copy constructor of the superclass.
     *
     * @param hierarchy hierarchy of the class
     * @param superName internal name of a superclass which has a copy constructor or gets it in this enhancement
     * @return internal name of the marker, {@code null} if the superclass is {@code Object}
     */
    static String marker(ClassHierarchy hierarchy, String superName) {
        if (ClassHierarchy.OBJECT.equals(superName)) {
            return null;
        }
        String marker = hierarchy.find(superName).getCopyConstructorMarker();
        return marker != null ? marker : hierarchy.newMarker(superName);
    }

    /**
     * Explains why the copy constructor of the class cannot call the one of the superclass.
     *
     * @param hierarchy hierarchy of the class
     * @param info class
     * @return problem or empty if it can
     */
    static Optional<String> problem(ClassHierarchy hierarchy, ClassInfo info) {
        String superName = info.getSuperName();
        if (superName == null || ClassHierarchy.OBJECT.equals(superName)) {
            return Optional.empty();
        }
        String superClass = superName.replace('/', '.');
        if (hierarchy.hasCopyConstructor(superName)) {
            return CopyConstructorNames.mayCall(hierarchy.newMarker(info.getName()), marker(hierarchy, superName))
                ? Optional.empty()
                : Optional.of(String.format("the copy constructor of superclass %s is written by build tools older "
                    + "than 2.4.0; compile it with newer ones or exclude this class", superClass));
        }
        if (hierarchy.find(superName) == null) {
            return Optional.of(String.format("superclass %s is not found or its class file cannot be read", superClass));
        }
        return Optional.of(String.format("superclass %s has no copy constructor; list it in %s or exclude this class",
            superClass, ClassMasks.RESOURCE));
    }

}
