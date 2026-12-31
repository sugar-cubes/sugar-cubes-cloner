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
package io.github.sugarcubes.cloner;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Annotation for applying {@link CopyAction} to types. It has no effect on enums, whose constants are always shared.
 *
 * @author Maxim Butov
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface TypePolicy {

    /**
     * Copy action for the type.
     *
     * @return copy action
     */
    CopyAction value();

    /**
     * Apply the action to subtypes: the subclasses, and the implementations of an interface. The annotation of the class
     * itself has priority, then the one of the nearest superclass, then those of the interfaces, of the class and of
     * its superclasses, nearest first.
     *
     * @return apply for subtypes
     */
    boolean applyToSubtypes() default false;

}
