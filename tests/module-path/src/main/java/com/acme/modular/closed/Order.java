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
package com.acme.modular.closed;

import java.util.ArrayList;
import java.util.List;

/**
 * Class with private final fields in a package not open to the cloner.
 */
public final class Order {

    private final String id;

    private final List<String> lines = new ArrayList<>();

    private final Order self = this;

    public Order(String id, String... lines) {
        this.id = id;
        for (String line : lines) {
            this.lines.add(line);
        }
    }

    /**
     * Tells whether the object is a deep copy of the original.
     *
     * @param original original
     * @return {@code true} for a deep copy
     */
    public boolean isCopyOf(Order original) {
        return this != original && id.equals(original.id) && lines != original.lines && lines.equals(original.lines)
            && self == this;
    }

}
