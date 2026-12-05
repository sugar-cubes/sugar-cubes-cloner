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

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class OrdersTest {

    @Test
    void copyIsANewOrderWithItsOwnLines() {
        Order order = new Order();
        order.setId(42L);
        order.setVersion(7);
        order.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        order.setCustomer(new Order.Customer("Acme"));
        order.getLines().add(new Order.Line("book", 2));
        Instant before = Instant.now();

        Order copy = Orders.copyOf(order);
        copy.getLines().get(0).setQuantity(5);

        Assertions.assertNull(copy.getId());
        Assertions.assertEquals(0, copy.getVersion());
        Assertions.assertFalse(copy.getCreatedAt().isBefore(before));
        Assertions.assertSame(order.getCustomer(), copy.getCustomer());
        Assertions.assertEquals("book", copy.getLines().get(0).getProduct());
        Assertions.assertEquals(2, order.getLines().get(0).getQuantity());
        Assertions.assertEquals(42L, order.getId());
    }

}
