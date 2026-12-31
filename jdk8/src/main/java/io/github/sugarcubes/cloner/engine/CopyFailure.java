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

import java.util.Collection;
import java.util.Map;

import io.github.sugarcubes.cloner.ClonerException;

/**
 * Failure of the copy of an object, remembered to name the object in the message.
 *
 * @author Maxim Butov
 */
final class CopyFailure {

    private static final String NULL_ELEMENT = ". Does a setting clear its elements (CopyAction.CLEAR), which it does "
        + "not accept as null? Share them (CopyAction.ORIGINAL), or set a copier for the collection.";

    final Throwable cause;

    private final Object original;

    /**
     * Creates the failure.
     *
     * @param original original object whose copy has failed
     * @param cause exception
     */
    CopyFailure(Object original, Throwable cause) {
        this.original = original;
        this.cause = cause;
    }

    /**
     * Tells whether the object has failed only because an object which it needs has failed in another place.
     *
     * @return {@code true} if the exception does not tell the cause
     */
    boolean isDependency() {
        return cause instanceof AbstractCopyContext.DependencyFailedException;
    }

    /**
     * Returns what {@code clone()} throws: the exception of the cloner or the error itself, any other exception with
     * the type of the object which could not be copied.
     *
     * @return exception
     */
    Throwable toThrow() {
        if (cause instanceof ClonerException || cause instanceof Error) {
            return cause;
        }
        boolean nullElement = cause instanceof NullPointerException
            && (original instanceof Collection || original instanceof Map);
        return new ClonerException(String.format("Cannot copy an object of %s: %s%s", original.getClass(), cause,
            nullElement ? NULL_ELEMENT : ""), cause);
    }

}
