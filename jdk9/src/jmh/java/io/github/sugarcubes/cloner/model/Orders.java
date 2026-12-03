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
package io.github.sugarcubes.cloner.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Sample graph of own classes for the benchmarks: orders with 10 lines each, their customers and addresses, 100
 * products shared by the lines; every line refers back to its order.
 *
 * @author Maxim Butov
 */
public final class Orders {

    private static final int PRODUCTS = 100;

    private static final int LINES = 10;

    private Orders() {
    }

    /**
     * Creates the orders, the same every time.
     *
     * @param count number of orders
     * @return orders
     */
    public static List<Order> sample(int count) {
        List<Product> products = new ArrayList<>();
        for (int i = 0; i < PRODUCTS; i++) {
            products.add(new Product("sku" + i, "product " + i, i * 0.1, i, new String[] {"a" + i % 5, "b" + i % 7}));
        }
        List<Order> orders = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Address address = new Address("street " + i, "city " + i % 10, 10000 + i, i * 0.01, i * 0.02);
            Customer customer = new Customer(i, "customer " + i, "c" + i + "@mail", i % 3 == 0, address);
            Order order = new Order(i, "N" + i, 1_700_000_000_000L + i, customer, address);
            for (int j = 0; j < LINES; j++) {
                order.add(products.get((i * 7 + j) % PRODUCTS), j + 1, 9.99 + j);
            }
            orders.add(order);
        }
        return orders;
    }

}
