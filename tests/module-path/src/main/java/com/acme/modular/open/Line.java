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
package com.acme.modular.open;

/**
 * Class with a constructor without arguments in a package open to the cloner.
 */
public final class Line {

    private String product;

    private int quantity;

    public Line() {
    }

    public Line(String product, int quantity) {
        this.product = product;
        this.quantity = quantity;
    }

    /**
     * Tells whether the object is a copy of the original.
     *
     * @param original original
     * @return {@code true} for a copy
     */
    public boolean isCopyOf(Line original) {
        return this != original && product.equals(original.product) && quantity == original.quantity;
    }

}
