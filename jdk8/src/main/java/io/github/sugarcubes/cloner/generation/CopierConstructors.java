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

import java.lang.invoke.MethodHandle;
import java.lang.ref.WeakReference;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;

/**
 * Constructors of the generated copier classes of the types by the signatures of their templates. Cloners share the
 * classes: everything else a copier needs is passed to its constructor. A constructor is referenced weakly here and
 * strongly by the copiers, so a class nobody uses any more is unloaded; a class which cannot be defined is remembered. A
 * class which cannot be defined without {@code Unsafe} may be defined with it, for a cloner whose toolset uses it.
 *
 * @author Maxim Butov
 */
final class CopierConstructors {

    private static final ClassValue<ConcurrentMap<String, WeakReference<MethodHandle>>> CONSTRUCTORS =
        new ClassValue<ConcurrentMap<String, WeakReference<MethodHandle>>>() {
            @Override
            protected ConcurrentMap<String, WeakReference<MethodHandle>> computeValue(Class<?> type) {
                return new ConcurrentHashMap<>();
            }
        };

    /**
     * Cached result of a class which cannot be defined.
     */
    private static final WeakReference<MethodHandle> FAILED = new WeakReference<>(null);

    /**
     * Cached result of a class which cannot be defined without {@code Unsafe}.
     */
    private static final WeakReference<MethodHandle> FAILED_WITHOUT_UNSAFE = new WeakReference<>(null);

    private CopierConstructors() {
    }

    /**
     * Returns the constructor of the class of the template from the cache, defines the class if needed.
     *
     * @param type copied type
     * @param signature signature of the template
     * @param unsafe whether the definer may use {@code Unsafe}
     * @param definer defines the class and returns its constructor, empty if the class cannot be defined
     * @return constructor, or empty if the class cannot be defined
     */
    static Optional<MethodHandle> get(Class<?> type, String signature, boolean unsafe,
        Supplier<Optional<MethodHandle>> definer) {
        ConcurrentMap<String, WeakReference<MethodHandle>> constructors = CONSTRUCTORS.get(type);
        while (true) {
            // a constructor defined now is held here until a copier holds it
            MethodHandle[] defined = new MethodHandle[1];
            WeakReference<MethodHandle> cached =
                constructors.compute(signature, (key, current) -> defineIfCollected(current, unsafe, definer, defined));
            if (cached == FAILED || cached == FAILED_WITHOUT_UNSAFE) {
                return Optional.empty();
            }
            MethodHandle constructor = defined[0] != null ? defined[0] : cached.get();
            if (constructor != null) {
                return Optional.of(constructor);
            }
            // collected right after the lookup: define the class again
        }
    }

    /**
     * Keeps the cached reference unless the constructor has been collected or is not defined yet, otherwise defines
     * the class.
     *
     * @param defined receives the constructor defined now
     */
    private static WeakReference<MethodHandle> defineIfCollected(WeakReference<MethodHandle> current, boolean unsafe,
        Supplier<Optional<MethodHandle>> definer, MethodHandle[] defined) {
        if (current == FAILED || (current == FAILED_WITHOUT_UNSAFE && !unsafe) || (current != null && current.get() != null)) {
            return current;
        }
        defined[0] = definer.get().orElse(null);
        return defined[0] != null ? new WeakReference<>(defined[0])
            : unsafe ? FAILED : FAILED_WITHOUT_UNSAFE;
    }

}
