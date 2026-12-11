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

import java.lang.reflect.Method;

import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;

/**
 * Gives the clone of a throwable the stack trace of the original, see
 * {@link io.github.sugarcubes.cloner.platform.LowLevelAccess#hidesStackTraces()}: the original builds it from the
 * hidden field when asked, a copy by fields does not get it. The original is made to build its stack trace and to
 * keep it in the field which is copied, by the private method of {@code Throwable}: the public methods may be
 * overridden, and {@code setStackTrace()} does nothing for an error which the JVM has created without a constructor
 * (a {@code StackOverflowError}).
 *
 * @param <T> type of the throwable
 * @author Maxim Butov
 */
final class StackTraceCopier<T> extends TwoPhaseObjectCopier<T> {

    /**
     * The method of {@code Throwable} which builds the stack trace and keeps it, {@code null} if the JVM has none.
     */
    private static final Method BUILD = buildMethod();

    private final TwoPhaseObjectCopier<T> copier;

    private static Method buildMethod() {
        try {
            Method method = Throwable.class.getDeclaredMethod("getOurStackTrace");
            method.setAccessible(true);
            return method;
        }
        catch (NoSuchMethodException | SecurityException e) {
            // another implementation of the class library
            return null;
        }
    }

    /**
     * Creates the copier.
     *
     * @param copier copier of the throwable by its fields
     */
    StackTraceCopier(TwoPhaseObjectCopier<T> copier) {
        this.copier = copier;
    }

    @Override
    public T allocate(T original) throws Exception {
        return copier.allocate(original);
    }

    @Override
    public void deepCopy(T original, T clone, CopyContext context) throws Exception {
        if (BUILD != null) {
            BUILD.invoke(original);
            copier.deepCopy(original, clone, context);
        }
        else {
            copier.deepCopy(original, clone, context);
            // the original builds its stack trace from the hidden field, the elements are immutable
            ((Throwable) clone).setStackTrace(((Throwable) original).getStackTrace());
        }
    }

}
