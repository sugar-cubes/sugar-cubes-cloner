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

import io.github.sugarcubes.cloner.CopyContext;
import io.github.sugarcubes.cloner.ObjectCopier;
import io.github.sugarcubes.cloner.TwoPhaseObjectCopier;

/**
 * Copiers of the user, by a setting of the cloner or by an annotation: the slot of the object remembers what the copier
 * asks the context for. The object may reference it in a way which the engine does not know, e.g. through a list which
 * the copier copies element by element, and an object created from values after it needs it complete, see
 * {@link References}.
 *
 * @author Maxim Butov
 */
final class UserCopiers {

    private static final String ENGINE = ObjectCopier.class.getPackage().getName() + ".engine.";

    private UserCopiers() {
    }

    /**
     * Copier of the user which creates the clone from what it asks for.
     */
    static final class SinglePhase<T> implements ObjectCopier<T> {

        private final ObjectCopier<T> copier;

        SinglePhase(ObjectCopier<T> copier) {
            this.copier = copier;
        }

        @Override
        public T copy(T original, CopyContext context) throws Exception {
            return copier.copy(original, remembering(context));
        }

    }

    /**
     * Copier of the user which fills the clone in the second phase.
     */
    static final class TwoPhase<T> extends TwoPhaseObjectCopier<T> {

        private final TwoPhaseObjectCopier<T> copier;

        TwoPhase(TwoPhaseObjectCopier<T> copier) {
            this.copier = copier;
        }

        @Override
        public T allocate(T original) throws Exception {
            return copier.allocate(original);
        }

        @Override
        public void deepCopy(T original, T clone, CopyContext context) throws Exception {
            AbstractCopyContext engine = (AbstractCopyContext) context;
            engine.runNested(() -> {
                copier.deepCopy(original, clone,
                    remembering(new RegistrationContext(engine, original, engine.slotOf(original))));
                return null;
            });
        }

    }

    /**
     * Returns the copier which remembers what the copier of the user asks for; a copier of the cloner, e.g.
     * {@link ObjectCopier#NOOP}, is returned as is.
     *
     * @param copier copier set by the user
     * @return copier
     */
    static ObjectCopier<?> of(ObjectCopier<?> copier) {
        if (copier == ObjectCopier.NOOP || copier == ObjectCopier.NULL
            || copier.getClass().getName().startsWith(ENGINE)) {
            return copier;
        }
        return copier instanceof TwoPhaseObjectCopier ? new TwoPhase<>((TwoPhaseObjectCopier<?>) copier)
            : new SinglePhase<>(copier);
    }

    /**
     * Tells whether the code of the user copies the objects of the copier.
     *
     * @param copier copier of an object
     * @return {@code true} for a copier of the user and for {@link io.github.sugarcubes.cloner.Copyable} objects
     */
    static boolean isOfUser(ObjectCopier<?> copier) {
        return copier instanceof SinglePhase || copier instanceof TwoPhase || copier instanceof CopyableCopier;
    }

    /**
     * Makes the context remember what it is asked for.
     *
     * @param context context given to a copier
     * @return the context
     */
    static CopyContext remembering(CopyContext context) {
        if (context instanceof RegistrationContext) {
            ((RegistrationContext) context).remember();
        }
        return context;
    }

}
