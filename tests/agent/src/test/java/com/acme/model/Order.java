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
package com.acme.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Final class with final fields, a subclass of a class with a copy constructor.
 */
public final class Order extends Base {

    private final List<Line> lines = new ArrayList<>();

    private final Order self = this;

    public Order(String id) {
        super(id, 1);
        constructed++;
    }

    public List<Line> getLines() {
        return lines;
    }

    public Order getSelf() {
        return self;
    }

}
