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

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ProductCacheTest {

    @Test
    void callersGetCopies() {
        ProductCache cache = new ProductCache(name -> {
            Product product = new Product(name);
            product.getCategories().add("books");
            return product;
        });

        Product first = cache.get("guide");
        first.getCategories().add("changed by a caller");
        Product second = cache.get("guide");

        Assertions.assertNotSame(first, second);
        Assertions.assertEquals(1, second.getCategories().size());
    }

}
