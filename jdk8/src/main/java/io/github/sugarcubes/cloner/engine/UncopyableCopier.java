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

import java.util.function.Supplier;

import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.UncopyableObjectException;

/**
 * Copier of a type whose objects are not copied: it refuses. A refusal is a copier, not a failure to choose one: an
 * object of such a type may have a predefined clone or be a constant of a copied class, and only the context knows, see
 * {@link AbstractCopyContext#copierOf(Object)}.
 *
 * @author Maxim Butov
 */
final class UncopyableCopier implements ObjectCopier<Object> {

    private final Supplier<UncopyableObjectException> refusal;

    /**
     * Creates the copier.
     *
     * @param refusal creates the exception, a new one for every refusal: it collects the holders of the object
     */
    UncopyableCopier(Supplier<UncopyableObjectException> refusal) {
        this.refusal = refusal;
    }

    /**
     * Creates the exception which refuses the object.
     *
     * @return exception
     */
    UncopyableObjectException refusal() {
        return refusal.get();
    }

    @Override
    public Object copy(Object original, CopyContext context) {
        throw refusal();
    }

}
