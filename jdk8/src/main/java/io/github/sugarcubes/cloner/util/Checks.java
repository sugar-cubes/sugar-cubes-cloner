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

/**
 * Arguments checking utilities.
 *
 * @author Maxim Butov
 */
public final class Checks {

    /**
     * Error for code blocks which normally must never be executed.
     *
     * @return nothing, throws {@link IllegalStateException}
     */
    public static IllegalStateException mustNotHappen() {
        throw mustNotHappen(null);
    }

    /**
     * Throws {@link IllegalStateException} with the cause.
     *
     * @param cause the exception which must not happen
     * @return never returns
     * @throws IllegalStateException always
     */
    public static IllegalStateException mustNotHappen(Throwable cause) {
        throw new IllegalStateException("Must not happen.", cause);
    }

    /**
     * Throws {@link IllegalArgumentException}.
     *
     * @param format format for exception message
     * @param args arguments for exception message
     * @return nothing, always throws {@link IllegalArgumentException}
     */
    public static IllegalArgumentException illegalArg(String format, Object... args) throws IllegalArgumentException {
        throw new IllegalArgumentException(args.length != 0 ? String.format(format, args) : format);
    }

    /**
     * Throws {@link IllegalArgumentException} if condition is true.
     *
     * @param condition condition
     * @param format format for exception message
     * @param args arguments for exception message
     */
    public static void illegalArg(boolean condition, String format, Object... args) throws IllegalArgumentException {
        if (condition) {
            throw illegalArg(format, args);
        }
    }

    /**
     * Checks the value is not null or throws exception.
     *
     * @param <T> object type
     * @param value value
     * @param format format for exception message
     * @param args arguments for exception message
     * @throws IllegalArgumentException if {@code value == null}
     */
    public static <T> void notNull(T value, String format, Object... args) throws IllegalArgumentException {
        illegalArg(value == null, format, args);
    }

    /**
     * Checks the value is not null or throws exception.
     *
     * @param <T> object type
     * @param value value
     * @param name name of the parameter
     * @throws IllegalArgumentException if {@code value == null}
     */
    public static <T> void argNotNull(T value, String name) throws IllegalArgumentException {
        notNull(value, "Argument '%s' must not be null.", name);
    }

    /**
     * Checks an array argument, e.g. varargs, and its elements are not null or throws exception.
     *
     * @param array array
     * @param name name of the parameter
     * @throws IllegalArgumentException if {@code array} or an element of it is {@code null}
     */
    public static void elementsNotNull(Object[] array, String name) throws IllegalArgumentException {
        argNotNull(array, name);
        for (Object element : array) {
            notNull(element, "Argument '%s' must not contain null.", name);
        }
    }

    /**
     * Checks the value is null or throws exception.
     *
     * @param value value
     * @param format format for exception message
     * @param args arguments for exception message
     * @throws IllegalArgumentException if {@code value != null}
     */
    public static void isNull(Object value, String format, Object... args) throws IllegalArgumentException {
        illegalArg(value != null, format, args);
    }

    /**
     * Utility class.
     */
    private Checks() {
    }

}
