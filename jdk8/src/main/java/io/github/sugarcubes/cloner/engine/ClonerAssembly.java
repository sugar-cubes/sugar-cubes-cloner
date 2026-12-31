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

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.function.Supplier;

import io.github.sugarcubes.cloner.Cloner;
import io.github.sugarcubes.cloner.CloningMode;
import io.github.sugarcubes.cloner.Toolsets;
import io.github.sugarcubes.cloner.TraversalAlgorithm;
import io.github.sugarcubes.cloner.util.Checks;
import io.github.sugarcubes.cloner.util.Lazy;
import io.github.sugarcubes.cloner.util.TypeCache;

/**
 * Assembly of the engine from the configuration of {@link io.github.sugarcubes.cloner.ReflectionClonerBuilder}: the
 * provider of copiers shared by the cloners which copy by default, the predefined clones, the copy contexts of the
 * modes; the policies are assembled by {@link CopyPolicies}.
 *
 * @author Maxim Butov
 */
public final class ClonerAssembly {

    /**
     * Provider of the cloners which copy by default: no policies, actions, copiers, values of fields or shallow types,
     * the default toolset. Their copiers are the same, so they share this provider, which keeps the copiers in the
     * classes: a cloner built for one call copies as fast as one reused, and no class loader is kept by the cache.
     */
    private static final Lazy<ReflectionCopierProvider> DEFAULT_PROVIDER =
        new Lazy<>(ClonerAssembly::createDefaultProvider);

    private ClonerAssembly() {
    }

    private static ReflectionCopierProvider createDefaultProvider() {
        return ReflectionCopierProvider.builder(Toolsets.defaults())
            .policies(null, EnumSettings.ofTypes(Collections.emptyMap(), CopyPolicies.typePolicy(null,
                Collections.emptyMap(), Collections.emptyMap(), Collections.emptyMap())),
                CopyPolicies.fieldPolicy(null, Collections.emptyMap(), Collections.emptyMap()))
            .caches(TypeCache.Kind.CLASS)
            .build();
    }

    /**
     * Returns the provider of the cloners which copy by default.
     *
     * @return provider
     */
    public static ReflectionCopierProvider defaultProvider() {
        return DEFAULT_PROVIDER.get();
    }

    /**
     * Returns the provider of copiers of a cloner with predefined clones. A predefined clone of an object has priority
     * over what its type or the object policy says: if the provider shares or clears some of the originals or has no
     * copier for them, another provider of the same settings is built, which chooses the copiers of such objects per object.
     *
     * @param provider provider of copiers of the settings
     * @param settings builder of a provider of the same settings
     * @param clones predefined clones by their originals
     * @return the provider, or the one which looks the originals up
     */
    public static ReflectionCopierProvider withPredefined(ReflectionCopierProvider provider,
        Supplier<ReflectionCopierProvider.Builder> settings, Map<Object, Object> clones) {
        List<Object> overridden = ObjectChoices.overridden(provider, clones);
        return overridden.isEmpty() ? provider : settings.get().predefined(overridden).build();
    }

    /**
     * Returns the predefined clones with the singletons read from static fields and the constants of the named
     * classes; a predefined clone has priority over a constant.
     *
     * @param provider provider of copiers, which reads the static fields and the constants
     * @param clones predefined clones of the configuration
     * @param singletonFields static fields whose values clones share
     * @param constantClasses classes whose constants clones share
     * @return predefined clones
     * @throws IllegalArgumentException if a field is {@code null} or its value has another clone
     */
    public static IdentityHashMap<Object, Object> predefinedClones(ReflectionCopierProvider provider,
        IdentityHashMap<Object, Object> clones, List<Field> singletonFields, List<Class<?>> constantClasses) {
        IdentityHashMap<Object, Object> result = new IdentityHashMap<>(clones);
        for (Field field : singletonFields) {
            Object value = provider.staticValue(field);
            Checks.illegalArg(value == null, "Field %s is null.", field);
            Object clone = result.putIfAbsent(value, value);
            Checks.illegalArg(clone != null && clone != value, "Clone for %s already set.", value);
        }
        for (Class<?> type : constantClasses) {
            for (Object constant : provider.constantsOfNamed(type)) {
                result.putIfAbsent(constant, constant);
            }
        }
        return result;
    }

    /**
     * Creates the cloner of the mode.
     *
     * @param provider provider of copiers
     * @param clones predefined clones
     * @param mode cloning mode
     * @param traversalAlgorithm traversal algorithm of the sequential mode or {@code null}, depth-first by default
     * @param executor executor of the parallel mode or {@code null}, the common pool by default
     * @return cloner
     * @throws IllegalStateException if the traversal algorithm or the executor does not fit the mode
     */
    public static Cloner cloner(ReflectionCopierProvider provider, Map<Object, Object> clones, CloningMode mode,
        TraversalAlgorithm traversalAlgorithm, ExecutorService executor) {
        Supplier<? extends AbstractCopyContext> contextSupplier;
        // the copiers of the types are chosen once for the copies of the cloner
        TypeTables tables = new TypeTables();
        switch (mode) {
            case RECURSIVE:
                Checks.isNull(traversalAlgorithm, "Traversal algorithm must be null for recursive mode.");
                Checks.isNull(executor, "Executor must be null for recursive mode.");
                contextSupplier = () -> new RecursiveCopyContext(provider, clones, tables);
                break;
            case SEQUENTIAL:
                Checks.isNull(executor, "Executor must be null for sequential mode.");
                TraversalAlgorithm traversal = traversalAlgorithm != null ? traversalAlgorithm
                    : TraversalAlgorithm.DEPTH_FIRST;
                contextSupplier = () -> new SequentialCopyContext(provider, clones, traversal, tables);
                break;
            case PARALLEL:
                Checks.isNull(traversalAlgorithm, "Traversal algorithm must be null for parallel mode.");
                ExecutorService threads = executor != null ? executor : ForkJoinPool.commonPool();
                contextSupplier = () -> new ParallelCopyContext(provider, clones, threads);
                break;
            default:
                throw Checks.mustNotHappen();
        }
        return new ClonerImpl(provider, contextSupplier);
    }

}
