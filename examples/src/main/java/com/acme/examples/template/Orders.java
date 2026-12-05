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
package com.acme.examples.template;

import java.time.Instant;

import io.github.sugarcubes.cloner.Cloner;
import io.github.sugarcubes.cloner.Cloners;
import io.github.sugarcubes.cloner.CopyAction;

/**
 * Creates new orders from existing ones ("order again"): the copy has its own lines, no identifier, the first version
 * and the time of its creation, and refers to the same customer.
 */
public final class Orders {

    /**
     * Built once and kept: cloners are thread safe.
     */
    private static final Cloner TEMPLATE = Cloners.builder()
        // a new entity: no identifier, the first version, created now
        .fieldValue(Order.class, "id", () -> null)
        .fieldValue(Order.class, "version", () -> 0)
        .fieldValue(Order.class, "createdAt", Instant::now)
        // another entity is referenced, not copied
        .typeAction(Order.Customer.class, CopyAction.ORIGINAL)
        .build();

    private Orders() {
    }

    /**
     * Returns a new order with the lines of the given one.
     *
     * @param order order
     * @return new order
     */
    public static Order copyOf(Order order) {
        return TEMPLATE.clone(order);
    }

}
