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
package io.github.sugarcubes.cloner.generation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marker of the copy constructors which the agent adds: the type of their first parameter, always {@code null}, and
 * their annotation, which {@link CopyConstructorLookup} reads. The build tools add an annotation type of this structure,
 * {@code $CopyConstructor}, to the package of the enhanced classes: such a class can be compiled against, and its
 * constructors can be listed, without the cloner.
 *
 * @author Maxim Butov
 */
@Target(ElementType.CONSTRUCTOR)
@Retention(RetentionPolicy.RUNTIME)
@interface CopyConstructor {

    /**
     * Returns the version of the contract between the constructor and the cloner, see
     * {@link CopyConstructors#CONTRACT}.
     *
     * @return version of the contract
     */
    int contract();

    /**
     * Returns the class of the cloner whose methods the constructor calls: {@link CopyConstructors}, as the class loader
     * of the enhanced class finds it. It is the class of another cloner if that loader sees another copy of the cloner,
     * or if the package of this copy was renamed (shaded).
     *
     * @return class of the cloner
     */
    Class<?> cloner();

    /**
     * Returns the marker of the copy constructor of the superclass which the constructor calls, as the class loader of
     * the enhanced class finds it: the superclass may have a constructor with another marker at run time, or its class
     * loader may have another class of this name.
     *
     * @return marker, {@code void.class} if the superclass is {@code Object}
     */
    Class<?> superMarker();

    /**
     * Returns the names of the instance fields declared by the class which the constructor copies.
     *
     * @return names of fields in any order
     */
    String[] fields();

}
