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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import io.github.sugarcubes.cloner.CopyAction;
import io.github.sugarcubes.cloner.CopyPolicy;
import io.github.sugarcubes.cloner.util.HotPath;

/**
 * Copy policy implementation based on {@link Map}.
 *
 * @param <I> input object type
 * @param <K> map key type
 *
 * @author Maxim Butov
 */
public abstract class AbstractMappedPolicy<I, K> implements CopyPolicy<I> {

    /**
     * Map (key, copy action).
     */
    private final Map<K, CopyAction> map;

    /**
     * Creates policy.
     *
     * @param map map (key, action)
     */
    public AbstractMappedPolicy(Map<K, CopyAction> map) {
        this(map, LinkedHashMap::new);
    }

    /**
     * Creates policy.
     *
     * @param map map (key, action)
     * @param mapCopyConstructor copy constructor of map as method reference
     */
    public AbstractMappedPolicy(Map<K, CopyAction> map, Function<Map<K, CopyAction>, Map<K, CopyAction>> mapCopyConstructor) {
        this.map = map.isEmpty() ? Collections.emptyMap() : mapCopyConstructor.apply(map);
    }

    /**
     * Returns copy action by key or default if not found.
     *
     * @param key key
     * @return copy action
     */
    protected CopyAction get(K key) {
        return map.getOrDefault(key, CopyAction.DEFAULT);
    }

    /**
     * Returns copy action by key.
     *
     * @param key key
     * @return copy action, {@code null} if not found
     */
    @HotPath("every object with an action of an object")
    final CopyAction find(K key) {
        return map.get(key);
    }

    /**
     * Returns map's entry set.
     *
     * @return map's entry set
     */
    protected Set<Map.Entry<K, CopyAction>> entrySet() {
        return map.entrySet();
    }

}
