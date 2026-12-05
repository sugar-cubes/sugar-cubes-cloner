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
package com.acme.examples.cache;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import io.github.sugarcubes.cloner.Cloners;

/**
 * A cache which returns defensive copies: a caller changing the product it got does not change the cached one, and
 * concurrent callers do not see each other's changes.
 */
public class ProductCache {

    private final Map<String, Product> products = new ConcurrentHashMap<>();

    private final Function<String, Product> loader;

    public ProductCache(Function<String, Product> loader) {
        this.loader = loader;
    }

    /**
     * Returns a copy of the cached product, loads it first if needed.
     *
     * @param name name
     * @return copy
     */
    public Product get(String name) {
        return Cloners.clone(products.computeIfAbsent(name, loader));
    }

}
