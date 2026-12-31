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

import java.lang.reflect.Field;

import io.github.sugarcubes.cloner.ClonerException;

/**
 * Checks of the clones written into fields without a check of the JVM.
 *
 * @author Maxim Butov
 */
public final class CloneChecks {

    private CloneChecks() {
    }

    /**
     * Checks that the clone fits the field of the original value. A copier of the application, a
     * {@link io.github.sugarcubes.cloner.Copyable} object and a predefined clone may give an object of another class,
     * and {@code Unsafe} would write it unchecked. A clone of the class of the original fits.
     *
     * @param field field
     * @param original original value of the field
     * @param clone clone of the value
     * @return the clone
     * @throws ClonerException if the clone does not fit
     */
    @HotPath("every reference field written without a check of the JVM")
    public static Object checkClone(Field field, Object original, Object clone) {
        if (clone != original && clone != null && clone.getClass() != original.getClass()) {
            checkType(field, clone);
        }
        return clone;
    }

    /**
     * Checks that the clone is an instance of the type of the field.
     *
     * @param field field
     * @param clone clone or {@code null}
     * @throws ClonerException if the clone does not fit
     */
    public static void checkType(Field field, Object clone) {
        if (clone != null && !field.getType().isInstance(clone)) {
            throw doesNotFit(field, clone, null);
        }
    }

    /**
     * Tells whether the clone is an instance of the type of the field.
     *
     * @param field field
     * @param clone clone, {@code null} fits
     * @return {@code true} if the clone fits
     */
    public static boolean fits(Field field, Object clone) {
        return clone == null || PrimitiveType.wrapper(field.getType()).isInstance(clone);
    }

    /**
     * Creates the exception for a clone which does not fit the field.
     *
     * @param field field
     * @param clone clone
     * @param cause exception which the clone has caused, or {@code null}
     * @return exception
     */
    public static ClonerException doesNotFit(Field field, Object clone, Throwable cause) {
        return new ClonerException(String.format("A clone of %s does not fit field %s: check the copiers, the "
            + "Copyable classes and the predefined clones of the configuration, a subclass of a Copyable class "
            + "must override copy().", clone.getClass(), field), cause);
    }

}
