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
package io.github.sugarcubes.cloner.agenttest;

import java.util.Optional;
import java.util.TreeMap;

import io.github.sugarcubes.cloner.Cloners;
import io.github.sugarcubes.cloner.Toolsets;

/**
 * What {@link ChildFirstLoaderTest} runs in the class loader of the application.
 */
public final class ChildFirstApplication {

    private static final class Order {

        final TreeMap<String, int[]> lines = new TreeMap<>();

        final Optional<int[]> discount = Optional.of(new int[] {5});

    }

    public static ClassLoader loaderOfCloner() {
        return Cloners.class.getClassLoader();
    }

    public static String defaultToolset() {
        return Toolsets.defaults().toString();
    }

    /**
     * Clones an object with private final fields in classes of the JDK.
     */
    public static String cloneOrder() {
        Order order = new Order();
        order.lines.put("tea", new int[] {1});
        Order clone = Cloners.clone(order);
        boolean cloned = clone != order && clone.lines.get("tea") != order.lines.get("tea")
            && clone.lines.get("tea")[0] == 1 && clone.discount.get() != order.discount.get()
            && clone.discount.get()[0] == 5;
        return cloned ? "cloned" : "not a deep clone";
    }

    private ChildFirstApplication() {
    }

}
