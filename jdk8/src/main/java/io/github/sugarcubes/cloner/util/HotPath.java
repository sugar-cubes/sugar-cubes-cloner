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
package io.github.sugarcubes.cloner.util;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks code run for every copied object, field or element of an array or a container: a change of it is checked by
 * the benchmarks before and after, see "Hot paths" in CONTRIBUTING.md. On a type it marks all instance methods
 * declared by the type, not its constructors and static methods.
 *
 * <p>The tests check the marked methods: their bytecode is not larger than 325 bytes ({@code FreqInlineSize} of
 * HotSpot, a larger hot method is not inlined into its callers) and they call no streams, create no {@code Optional}
 * and look up nothing by the reflection.</p>
 *
 * @author Maxim Butov
 */
@Retention(RetentionPolicy.CLASS)
@Target({ElementType.TYPE, ElementType.METHOD, ElementType.CONSTRUCTOR})
public @interface HotPath {

    /**
     * Tells what runs the code so often, if it is not obvious, e.g. "every object copied by a single-phase copier".
     *
     * @return description
     */
    String value() default "";

}
