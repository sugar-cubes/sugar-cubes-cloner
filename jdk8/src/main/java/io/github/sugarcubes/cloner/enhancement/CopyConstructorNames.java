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

import java.util.stream.Stream;

/**
 * Names of the copy constructors in bytecode, the same as in {@code CopyConstructors} and {@code CopyConstructorLookup}
 * of the package {@code io.github.sugarcubes.cloner.generation}, which a test compares: this package does not depend on
 * the rest of the cloner, the build tools contain a copy of it.
 *
 * <p>A copy constructor is {@code C(marker, C original, Object context)}. The marker is an annotation type, which also
 * annotates the constructor. The build tools put it into the package of the class, so the enhanced classes refer to no
 * class of the cloner in their signatures; the agent, which cannot add classes to a package, uses the one of the
 * cloner. The build tools before 2.4.0 wrote {@code C(CopyConstructors marker, C original, CopyContext context)}
 * without an annotation.</p>
 *
 * @author Maxim Butov
 */
final class CopyConstructorNames {

    /**
     * Internal name of {@code CopyConstructors}: the class of the helper methods which copy constructors call, and the
     * marker of the copy constructors of the build tools before 2.4.0.
     */
    static final String COPY_CONSTRUCTORS = "io/github/sugarcubes/cloner/generation/CopyConstructors";

    /**
     * Internal name of {@code CopyContext}.
     */
    static final String COPY_CONTEXT = "io/github/sugarcubes/cloner/CopyContext";

    /**
     * Internal name of the marker of the cloner, for the classes enhanced by the agent.
     */
    static final String CLONER_MARKER = "io/github/sugarcubes/cloner/generation/CopyConstructor";

    /**
     * Beginning of the simple name of the marker in the package of a class.
     */
    static final String MARKER = "$CopyConstructor";

    /**
     * Ends of the simple names of the markers which the build tools write: none for Java, a language of the Gradle
     * plugin, which compiles every language to its own directory.
     */
    private static final String[] MARKER_SUFFIXES = {"", "Kotlin", "Scala", "Groovy"};

    /**
     * Element of the marker: the version of the contract.
     */
    static final String CONTRACT_ELEMENT = "contract";

    /**
     * Element of the marker: the class of the cloner which the constructor calls.
     */
    static final String CLONER_ELEMENT = "cloner";

    /**
     * Element of the marker: the marker of the constructor of the superclass which the constructor calls, {@code void}
     * if the superclass is {@code Object}.
     */
    static final String SUPER_MARKER_ELEMENT = "superMarker";

    /**
     * Element of the marker: the names of the copied fields.
     */
    static final String FIELDS_ELEMENT = "fields";

    /**
     * Version of the contract of the copy constructors which are added.
     */
    static final int CONTRACT = 2;

    private CopyConstructorNames() {
    }

    /**
     * Returns the internal name of the marker in the package of the class.
     *
     * @param internalName internal name of the class
     * @param suffix end of the simple name, empty for one marker in the package
     * @return internal name of the marker
     */
    static String marker(String internalName, String suffix) {
        return internalName.substring(0, internalName.lastIndexOf('/') + 1) + MARKER + suffix;
    }

    /**
     * Returns the markers which the copy constructor of the class may have.
     *
     * @param internalName internal name of the class
     * @return internal names of the markers
     */
    static Stream<String> possibleMarkers(String internalName) {
        return Stream.concat(Stream.of(CLONER_MARKER, COPY_CONSTRUCTORS),
            Stream.of(MARKER_SUFFIXES).map(suffix -> marker(internalName, suffix)));
    }

    /**
     * Returns the descriptor of the copy constructor of the class.
     *
     * @param marker internal name of the marker
     * @param internalName internal name of the class
     * @return constructor descriptor
     */
    static String descriptor(String marker, String internalName) {
        return String.format("(L%s;L%s;L%s;)V", marker, internalName,
            isOld(marker) ? COPY_CONTEXT : ClassHierarchy.OBJECT);
    }

    /**
     * Returns the marker of a constructor of the class.
     *
     * @param internalName internal name of the class
     * @param descriptor descriptor of the constructor
     * @return internal name of the marker, {@code null} if the constructor is not a copy constructor
     */
    static String markerOf(String internalName, String descriptor) {
        int end = descriptor.indexOf(';');
        if (!descriptor.startsWith("(L") || end < 0) {
            return null;
        }
        String marker = descriptor.substring(2, end);
        boolean known = isOld(marker) || CLONER_MARKER.equals(marker) || marker.startsWith(marker(internalName, ""));
        return known && descriptor.equals(descriptor(marker, internalName)) ? marker : null;
    }

    /**
     * Tells whether the marker is the one of the copy constructors of the build tools before 2.4.0.
     *
     * @param marker internal name of the marker
     * @return {@code true} for the old marker
     */
    static boolean isOld(String marker) {
        return COPY_CONSTRUCTORS.equals(marker);
    }

    /**
     * Tells whether the copy constructor of a class may call the one of its superclass: the old constructors and the
     * present ones do not call each other, and the constructors of the build tools do not call those of the agent,
     * which a superclass has only while it is loaded.
     *
     * @param marker marker of the class
     * @param superMarker marker of the superclass
     * @return {@code true} if it may
     */
    static boolean mayCall(String marker, String superMarker) {
        return isOld(marker) == isOld(superMarker)
            && (CLONER_MARKER.equals(marker) || !CLONER_MARKER.equals(superMarker));
    }

}
