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

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodType;

import io.github.sugarcubes.cloner.ClonerException;
import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.generation.CopyConstructors;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Copier which creates the clone by the copy constructor of the class, see {@link CopyConstructors}. The constructor
 * registers the clone before copying the fields, the context runs it as the second phase of the clone: holes of
 * reference cycles are filled later.
 *
 * @param <T> object type
 * @author Maxim Butov
 */
final class ConstructorCopier<T> implements ObjectCopier<T> {

    /**
     * Type of the copy constructor: the markers of different classes are of different types.
     */
    static final MethodType TYPE = MethodType.methodType(Object.class, Object.class, Object.class, CopyContext.class);

    /**
     * Copy constructor of the type {@link #TYPE}.
     */
    private final MethodHandle constructor;

    /**
     * Creates the copier.
     *
     * @param constructor copy constructor of the type {@link #TYPE}
     */
    ConstructorCopier(MethodHandle constructor) {
        this.constructor = constructor;
    }

    @HotPath
    @Override
    public T copy(T original, CopyContext context) throws Exception {
        return construct(original, context);
    }

    /**
     * Calls the copy constructor.
     *
     * @param original original object
     * @param context context which registers the clone
     * @return clone
     * @throws Exception if copying fails
     */
    @HotPath
    @SuppressWarnings("unchecked")
    T construct(T original, CopyContext context) throws Exception {
        try {
            return (T) (Object) constructor.invokeExact((Object) null, (Object) original, context);
        }
        catch (Exception | Error e) {
            throw e;
        }
        catch (Throwable e) {
            throw new ClonerException(e);
        }
    }

}
