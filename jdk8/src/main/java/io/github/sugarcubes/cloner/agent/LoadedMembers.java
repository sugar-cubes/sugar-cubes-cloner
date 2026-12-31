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
package io.github.sugarcubes.cloner.agent;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;

import io.github.sugarcubes.cloner.enhancement.LoadedCopyConstructors;
import io.github.sugarcubes.cloner.platform.JdkPlatform;
import io.github.sugarcubes.cloner.platform.LowLevelAccess;

/**
 * Members of a loaded class which come with its copy constructor. Reflection lists all constructors or none: it fails
 * if a class in the signature of any of them is absent, e.g. of an optional library. The members are then looked up
 * one by one, which loads the classes of their own signatures only.
 *
 * @author Maxim Butov
 */
final class LoadedMembers {

    private LoadedMembers() {
    }

    /**
     * Finds the copy constructor of the class.
     *
     * @param type loaded class
     * @return internal name of the marker of the copy constructor, empty if the class has none
     */
    static Optional<String> markerOf(Class<?> type) {
        try {
            return LoadedCopyConstructors.markerOf(type);
        }
        catch (NoClassDefFoundError e) {
            return LoadedCopyConstructors.possibleDescriptors(type.getName().replace('.', '/')).entrySet().stream()
                .filter(constructor -> hasConstructor(type, constructor.getValue()))
                .map(Map.Entry::getKey)
                .findFirst();
        }
    }

    private static boolean hasConstructor(Class<?> type, String descriptor) {
        try {
            lookup().findConstructor(type, MethodType.fromMethodDescriptorString(descriptor, type.getClassLoader()));
            return true;
        }
        catch (ReflectiveOperationException | TypeNotPresentException e) {
            // the class has no such constructor, or there is no such marker
            return false;
        }
    }

    /**
     * Tells whether the class declares the field, which comes with a copy constructor: {@code serialVersionUID}.
     *
     * @param type loaded class
     * @param name name of a static field of the type {@code long}
     * @return {@code true} if it does
     */
    static boolean hasField(Class<?> type, String name) {
        try {
            return Arrays.stream(type.getDeclaredFields()).anyMatch(field -> field.getName().equals(name));
        }
        catch (NoClassDefFoundError e) {
            return hasStaticLong(type, name);
        }
    }

    private static boolean hasStaticLong(Class<?> type, String name) {
        try {
            MethodHandle getter = lookup().findStaticGetter(type, name, long.class);
            // the lookup finds a field of a superclass too
            return lookup().revealDirect(getter).getDeclaringClass() == type;
        }
        catch (ReflectiveOperationException e) {
            return false;
        }
    }

    /**
     * The agent opens the package of the lookup to the cloner, see {@link LowLevelAccess#trustedLookup()}.
     */
    private static MethodHandles.Lookup lookup() {
        return JdkPlatform.current().lowLevelAccess().trustedLookup();
    }

}
